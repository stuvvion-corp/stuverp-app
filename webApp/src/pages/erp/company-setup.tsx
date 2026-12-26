import { useState } from 'react';
import { Field } from '@/components/shared/form-dialog';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { api, errorMessage } from '@/lib/api';
import type { Row } from './engine';

/** Alta por RUC: el SRI entrega los datos, el backend propone obligaciones y nada se crea hasta que la persona confirma. */
export function CompanySetup({ canSeed, onDone }: { canSeed: boolean; onDone: () => void }) {
    const [ruc, setRuc] = useState('');
    const [preview, setPreview] = useState<Row | null>(null);
    const [form, setForm] = useState({ code: '', legalName: '', chart: canSeed, branches: true });
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [notice, setNotice] = useState<string | null>(null);

    const run = async (task: () => Promise<void>) => {
        setBusy(true); setError(null); setNotice(null);
        try { await task(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
    };
    const lookup = () => run(async () => {
        setPreview(null);
        const p = await api.get<Row>(`api/v1/org/company-setup/ruc/${encodeURIComponent(ruc)}`);
        setPreview(p);
        setForm((f) => ({ ...f, code: p.proposal?.suggestedCode ?? `E${p.ruc.slice(4, 10)}`, legalName: p.taxpayer?.legalName ?? '' }));
    });
    const establishments: Row[] = preview?.taxpayer?.establishments?.filter((e: Row) => e.active) ?? [];

    const confirm = () => run(async () => {
        const entity = await api.post<Row>('api/v1/org/entities', { code: form.code, legalName: form.legalName, taxId: preview!.ruc, countryCode: 'EC', currency: 'USD' });
        // La empresa ya existe: si algo falla después se avisa qué quedó pendiente, sin reintentar el registro.
        const done = [`Empresa ${entity.legalName} registrada`];
        setPreview(null);
        try {
            if (form.branches) {
                for (const e of establishments) await api.post(`api/v1/org/entities/${entity.id}/branches`, { code: e.code, name: (e.name || e.address || `Establecimiento ${e.code}`).slice(0, 200) });
                if (establishments.length) done.push(`${establishments.length} sucursales`);
            }
            if (form.chart) done.push(`plan de cuentas: ${(await api.postEmpty<Row>('api/v1/gl/accounts/seed')).created} cuentas nuevas`);
        } finally {
            setNotice(done.join(' · '));
            onDone();
        }
    });

    const t = preview?.taxpayer;
    const p = preview?.proposal;
    return (
        <section className="grid gap-3">
            <h2 className="text-lg font-semibold">Alta por RUC</h2>
            <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void lookup(); }}>
                <Field label="RUC o cédula"><Input inputMode="numeric" value={ruc} onChange={(e) => { setRuc(e.target.value.replace(/\D/g, '').slice(0, 13)); setPreview(null); }} /></Field>
                <Button type="submit" disabled={busy || (ruc.length !== 10 && ruc.length !== 13)}>Consultar SRI</Button>
            </form>
            {error && <Alert variant="destructive">{error}</Alert>}
            {notice && <Alert>{notice}</Alert>}
            {preview && (
                <div className="grid gap-3 rounded-md border p-4 text-sm">
                    {preview.message && <Alert>{preview.message}</Alert>}
                    {t && <p>{[t.legalName, t.status, t.taxpayerType, [t.regime, t.category].filter(Boolean).join(' '), t.activity].filter(Boolean).join(' · ')}</p>}
                    {p?.obligations.length > 0 && <ul className="list-disc pl-5">{p.obligations.map((o: Row) => <li key={o.name}><strong>{o.name}</strong> ({o.frequency}): {o.detail}</li>)}</ul>}
                    {p?.warnings.map((w: string) => <Alert key={w}>{w}</Alert>)}
                    {p && <p className="text-muted-foreground">Orientación según los datos del SRI. Confírmela con su contador.</p>}
                    {preview.alreadyRegistered ? <Alert>Este RUC ya está registrado.</Alert> : (
                        <>
                            <Field label="Código interno"><Input value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.slice(0, 20) })} /></Field>
                            <Field label="Razón social"><Input value={form.legalName} onChange={(e) => setForm({ ...form, legalName: e.target.value.slice(0, 200) })} /></Field>
                            {establishments.length > 0 && <label className="flex items-center gap-2"><input type="checkbox" checked={form.branches} onChange={(e) => setForm({ ...form, branches: e.target.checked })} />Crear {establishments.length} sucursales según los establecimientos del SRI</label>}
                            {canSeed && <label className="flex items-center gap-2"><input type="checkbox" checked={form.chart} onChange={(e) => setForm({ ...form, chart: e.target.checked })} />Crear el plan de cuentas base</label>}
                            <Button className="justify-self-start" disabled={busy || !form.code.trim() || !form.legalName.trim()} onClick={() => void confirm()}>Confirmar y crear</Button>
                        </>
                    )}
                </div>
            )}
        </section>
    );
}
