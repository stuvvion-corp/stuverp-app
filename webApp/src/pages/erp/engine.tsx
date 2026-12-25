import type { ColumnDef } from '@tanstack/react-table';
import { useEffect, useState, type ReactNode } from 'react';
import { ConfirmDialog } from '@/components/shared/confirm-dialog';
import { Field, FormDialog } from '@/components/shared/form-dialog';
import { NativeSelect } from '@/components/shared/native-select';
import { QueryState } from '@/components/shared/query-state';
import { Actions } from '@/components/table/cells';
import { DataTable } from '@/components/table/datatable';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Textarea } from '@/components/ui/textarea';
import { useApi } from '@/hooks/use-api';
import { api } from '@/lib/api';

/**
 * Motor declarativo de las pantallas del ERP: cada módulo describe sus listados, columnas y operaciones, y aquí se resuelven
 * carga, formularios, confirmaciones y detalle. El backend es la autoridad de validación y permisos.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export type Row = Record<string, any>;
export type Lookups = Record<string, Row[]>;
export type Can = (permission: string) => boolean;

export type FieldDef = {
    name: string; label: string;
    type?: 'text' | 'decimal' | 'int' | 'date' | 'month' | 'select' | 'textarea' | 'check' | 'file' | 'lines';
    optional?: boolean; initial?: unknown;
    options?: Array<[string, string]>;
    /** Opciones leídas del backend. */
    source?: { path: string; label: (r: Row) => string; value?: (r: Row) => string; filter?: (r: Row) => boolean };
    fields?: FieldDef[];
};

export type Act = {
    label: string; perm?: string; show?: (row: Row) => boolean; destructive?: boolean;
    fields?: FieldDef[] | ((row: Row) => FieldDef[]);
    description?: string | ((row: Row) => string);
    /** Devuelve un aviso para mostrar, si corresponde. */
    run: (values: Row, row: Row) => Promise<unknown>;
};

export type Resource = {
    title: string; perm?: string; filters?: FieldDef[];
    /** Sin listado: solo operaciones. */
    path?: (filters: Row) => string;
    rows?: (data: unknown) => Row[];
    lookups?: Record<string, string>;
    columns: Array<[string, (row: Row, lk: Lookups) => ReactNode]>;
    create?: Act[]; actions?: Act[];
    detail?: (row: Row) => Resource[];
};

const DECIMAL = /^\d{1,12}([.,]\d{1,4})?$/;

const initialValue = (f: FieldDef): unknown => f.initial ?? (f.type === 'check' ? false : f.type === 'lines' ? [{}] : '');

function initialValues(fields: FieldDef[]): Row {
    return Object.fromEntries(fields.map((f) => [f.name, initialValue(f)]));
}

function valid(fields: FieldDef[], v: Row): boolean {
    return fields.every((f) => {
        const x = v[f.name] ?? f.initial;
        if (f.type === 'check') return true;
        if (f.type === 'lines') return (f.optional && !(x as Row[] | undefined)?.some(filled)) || ((x as Row[]) ?? []).filter(filled).length > 0 && (x as Row[]).filter(filled).every((l) => valid(f.fields!, l));
        if (x === undefined || x === '') return !!f.optional;
        if (f.type === 'decimal') return DECIMAL.test(String(x));
        if (f.type === 'int') return /^\d{1,9}$/.test(String(x));
        return true;
    });
}

const filled = (line: Row) => Object.values(line).some((x) => x !== '' && x !== false && x !== undefined);

/** Quita vacíos, normaliza la coma decimal y descarta líneas en blanco. */
function clean(fields: FieldDef[], v: Row): Row {
    const out: Row = {};
    for (const f of fields) {
        const x = v[f.name] ?? f.initial;
        if (f.type === 'lines') out[f.name] = ((x as Row[]) ?? []).filter(filled).map((l) => clean(f.fields!, l));
        else if (f.type === 'check') out[f.name] = !!x;
        else if (x !== undefined && x !== '') out[f.name] = f.type === 'decimal' ? String(x).replace(',', '.') : f.type === 'int' ? Number(x) : x;
    }
    return out;
}

function Control({ f, value, onChange }: { f: FieldDef; value: unknown; onChange: (v: unknown) => void }) {
    const source = useApi<Row[]>(f.source?.path ?? null);
    if (f.type === 'check') {
        return <label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={!!value} onChange={(e) => onChange(e.target.checked)} />{f.label}</label>;
    }
    if (f.type === 'lines') return <Lines f={f} value={(value as Row[]) ?? []} onChange={onChange} />;
    const text = String(value ?? '');
    let input: ReactNode;
    if (f.type === 'select') {
        const options: Array<[string, string]> = f.options ?? (source.data ?? []).filter(f.source?.filter ?? (() => true)).map((r) => [(f.source?.value ?? ((x: Row) => x.id))(r), f.source!.label(r)]);
        input = (
            <NativeSelect value={text} onChange={(e) => onChange(e.target.value)} aria-label={f.label}>
                <option value="">{source.loading ? 'Cargando…' : 'Selecciona'}</option>
                {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
            </NativeSelect>
        );
    } else if (f.type === 'textarea') {
        input = <Textarea rows={5} value={text} onChange={(e) => onChange(e.target.value)} />;
    } else if (f.type === 'file') {
        input = <Input type="file" multiple accept=".xml,text/xml" onChange={(e) => {
            void Promise.all(Array.from(e.target.files ?? []).map(async (file) => ({ fileName: file.name, xml: await file.text() }))).then((files) => onChange(files.length ? files : ''));
        }} />;
    } else {
        input = <Input type={f.type === 'date' || f.type === 'month' ? f.type : 'text'} inputMode={f.type === 'decimal' ? 'decimal' : f.type === 'int' ? 'numeric' : undefined} value={text} onChange={(e) => onChange(e.target.value)} />;
    }
    return <Field label={f.optional ? `${f.label} (opcional)` : f.label}>{input}{source.error && <span className="text-xs text-destructive">{source.error}</span>}</Field>;
}

function Lines({ f, value, onChange }: { f: FieldDef; value: Row[]; onChange: (v: Row[]) => void }) {
    return (
        <div className="grid gap-2">
            <span className="text-sm font-medium">{f.label}</span>
            {value.map((line, i) => (
                <div key={i} className="grid gap-2 rounded-md border p-3">
                    {f.fields!.map((sub) => <Control key={sub.name} f={sub} value={line[sub.name] ?? sub.initial} onChange={(x) => onChange(value.map((l, j) => (j === i ? { ...l, [sub.name]: x } : l)))} />)}
                    {value.length > 1 && <Button type="button" size="sm" variant="ghost" onClick={() => onChange(value.filter((_, j) => j !== i))}>Quitar línea</Button>}
                </div>
            ))}
            <Button type="button" size="sm" variant="outline" onClick={() => onChange([...value, {}])}>Agregar línea</Button>
        </div>
    );
}

/** Formulario o confirmación de una operación. */
export function ActionDialog({ act, row, onClose, onDone }: { act: Act; row: Row; onClose: () => void; onDone: (notice: string | null) => void }) {
    const fields = typeof act.fields === 'function' ? act.fields(row) : act.fields;
    const [values, setValues] = useState<Row>(() => initialValues(fields ?? []));
    const description = typeof act.description === 'function' ? act.description(row) : act.description;
    const submit = async () => {
        const result = await act.run(clean(fields ?? [], values), row);
        onDone(typeof result === 'string' ? result : null);
    };
    if (!fields) {
        return <ConfirmDialog open onOpenChange={(o) => !o && onClose()} title={act.label} description={description ?? '¿Confirmas la operación?'} confirmLabel={act.label} destructive={act.destructive} onConfirm={submit} />;
    }
    return (
        <FormDialog open onOpenChange={(o) => !o && onClose()} title={act.label} description={description} submitLabel="Guardar" canSubmit={valid(fields, values)} onSubmit={submit}>
            <div className="grid max-h-[60vh] gap-3 overflow-y-auto pr-1">
                {fields.map((f) => <Control key={f.name} f={f} value={values[f.name]} onChange={(x) => setValues((v) => ({ ...v, [f.name]: x }))} />)}
            </div>
        </FormDialog>
    );
}

function useLookups(paths: Record<string, string> | undefined): Lookups {
    const [data, setData] = useState<Lookups>({});
    const key = JSON.stringify(paths ?? {});
    useEffect(() => {
        let live = true;
        Object.entries(paths ?? {}).forEach(([name, path]) => {
            // Un catálogo sin permiso solo deja de traducir identificadores; el listado principal sigue funcionando.
            api.get<Row[]>(path).then((r) => { if (live) setData((d) => ({ ...d, [name]: r })); }).catch(() => undefined);
        });
        return () => { live = false; };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [key]);
    return data;
}

export function ResourceView({ r, can, onChanged }: { r: Resource; can: Can; onChanged?: () => void }) {
    const [filters, setFilters] = useState<Row>(() => initialValues(r.filters ?? []));
    const ready = valid(r.filters ?? [], filters);
    const list = useApi<unknown>(ready && r.path ? r.path(filters) : null);
    const lookups = useLookups(r.lookups);
    const [pending, setPending] = useState<{ act: Act; row: Row } | null>(null);
    const [open, setOpen] = useState<Row | null>(null);
    const [notice, setNotice] = useState<string | null>(null);

    const rows = list.data ? (r.rows ? r.rows(list.data) : (list.data as Row[])) : [];
    const allowed = (a: Act) => !a.perm || can(a.perm);
    const rowActions = (row: Row) => (r.actions ?? []).filter((a) => allowed(a) && (a.show?.(row) ?? true));
    const columns: ColumnDef<Row>[] = [
        ...r.columns.map(([header, render], i): ColumnDef<Row> => ({
            id: `c${i}`, header,
            cell: ({ row }) => (i === 0 && r.detail
                ? <button type="button" className="text-left font-medium hover:underline" onClick={() => setOpen(row.original)}>{render(row.original, lookups)}</button>
                : render(row.original, lookups)),
        })),
        ...(r.actions ? [{
            id: 'actions', header: '',
            cell: ({ row }: { row: { original: Row } }) => <Actions>{rowActions(row.original).map((a) => <Button key={a.label} size="sm" variant="outline" onClick={() => setPending({ act: a, row: row.original })}>{a.label}</Button>)}</Actions>,
        } as ColumnDef<Row>] : []),
    ];
    const refresh = () => { void list.reload(); onChanged?.(); };

    return (
        <section className="grid gap-3">
            <div className="flex flex-wrap items-end justify-between gap-2">
                <h2 className="text-lg font-semibold">{r.title}</h2>
                <div className="flex flex-wrap items-end gap-2">
                    {r.filters?.map((f) => <Control key={f.name} f={f} value={filters[f.name]} onChange={(x) => setFilters((v) => ({ ...v, [f.name]: x }))} />)}
                    {(r.create ?? []).filter(allowed).map((a) => <Button key={a.label} size="sm" onClick={() => setPending({ act: a, row: filters })}>{a.label}</Button>)}
                </div>
            </div>
            {notice && <Alert className="whitespace-pre-line">{notice}</Alert>}
            {r.path && (
                <QueryState loading={list.loading} error={list.error} onRetry={list.reload}>
                    <DataTable columns={columns} data={rows} emptyState="Sin resultados" />
                </QueryState>
            )}
            {open && r.detail && (
                <div className="grid gap-4 border-l-2 pl-4">
                    <Button size="sm" variant="ghost" className="justify-self-start" onClick={() => setOpen(null)}>Cerrar detalle</Button>
                    {r.detail(open).map((d) => <ResourceView key={`${open.id}-${d.title}`} r={d} can={can} onChanged={refresh} />)}
                </div>
            )}
            {pending && <ActionDialog act={pending.act} row={pending.row} onClose={() => setPending(null)} onDone={(n) => { setNotice(n); refresh(); }} />}
        </section>
    );
}
