import { Activity, Route } from 'lucide-react';
import { useState } from 'react';
import { Empty, Legend, num, Panel, Segmented, StackedArea, Stat } from '@/components/glass';
import { PageHeader } from '@/components/shared/page-header';
import { QueryState } from '@/components/shared/query-state';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { useApi } from '@/hooks/use-api';
import { api, errorMessage } from '@/lib/api';
import { dateTime } from '@/lib/format';
import type { ObservabilityOverview, ObservabilityPeriod, RequestLogPage } from '@/lib/observability-types';
import { cn } from '@/lib/utils';

const PERIODS = ['24h', '7d', '30d'] as const;
const PERIOD_LABEL: Record<ObservabilityPeriod, string> = { '24h': '24 horas', '7d': '7 días', '30d': '30 días' };
const VIEWS = ['overview', 'requests'] as const;
type View = (typeof VIEWS)[number];
const VIEW_LABEL: Record<View, string> = { overview: 'Resumen', requests: 'Peticiones' };
const FILTERS = ['all', '400', '500'] as const;
type Filter = (typeof FILTERS)[number];
const FILTER_LABEL: Record<Filter, string> = { all: 'Todas', '400': 'Con error', '500': 'Error del servidor' };
const BASE = 'api/v1/observability';

/** Uso y salud del ERP para el propietario: personas activas, peticiones, errores y tiempos de respuesta. */
export default function Observability() {
    const [period, setPeriod] = useState<ObservabilityPeriod>('7d');
    const [view, setView] = useState<View>('overview');
    return (
        <>
            <PageHeader title="Observabilidad" description="Cómo usa tu organización el ERP" />
            <div className="flex flex-wrap items-center justify-between gap-3">
                <Segmented label="Sección" value={view} options={VIEWS} onChange={setView} format={(v) => VIEW_LABEL[v]} />
                <Segmented label="Periodo" value={period} options={PERIODS} onChange={setPeriod} format={(p) => PERIOD_LABEL[p]} />
            </div>
            {view === 'overview' ? <Overview period={period} /> : <Requests key={period} period={period} />}
        </>
    );
}

function change(now: number, before: number): string {
    if (before === 0) return 'Sin datos del periodo anterior';
    const pct = Math.round(((now - before) / before) * 100);
    return pct === 0 ? 'Igual que el periodo anterior' : `${pct > 0 ? '+' : ''}${pct} % frente al periodo anterior`;
}

function Overview({ period }: { period: ObservabilityPeriod }) {
    const { data, loading, error, reload } = useApi<ObservabilityOverview>(`${BASE}/overview`, { period });
    return <QueryState loading={loading && !data} error={error} onRetry={reload}>{data && <OverviewContent data={data} />}</QueryState>;
}

function OverviewContent({ data }: { data: ObservabilityOverview }) {
    const { totals: t, previous, series, routes } = data;
    const failed = t.errors4xx + t.errors5xx;
    const label = (at: string) =>
        new Date(at).toLocaleString('es-EC', { timeZone: 'America/Guayaquil', ...(data.period === '24h' ? { hour: '2-digit', minute: '2-digit' } : { day: 'numeric', month: 'short' }) });

    return (
        <div className="grid gap-4">
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
                <Stat label="Personas activas" value={num(t.users)} hint={change(t.users, previous.users)} />
                <Stat label="Peticiones" value={num(t.requests)} hint={change(t.requests, previous.requests)} />
                <Stat label="Con error" value={num(failed)} hint={`${num(t.errors4xx)} rechazadas, ${num(t.errors5xx)} del servidor`} />
                <Stat label="Tiempo de respuesta" value={`${num(t.p50Ms)} ms`} hint={`El 95 % en menos de ${num(t.p95Ms)} ms`} />
            </div>
            <Panel icon={<Activity className="size-4" />} title="Peticiones"
                action={<Legend items={[{ label: 'Correctas', color: 'var(--ok)' }, { label: 'Con error', color: 'var(--bad)' }]} />}>
                {t.requests === 0 || series.length < 2 ? <Empty>Sin actividad suficiente en este periodo.</Empty> : (
                    <StackedArea labels={series.map((p) => label(p.at))} series={[
                        { name: 'Correctas', color: 'var(--ok)', values: series.map((p) => p.requests - p.errors) },
                        { name: 'Con error', color: 'var(--bad)', values: series.map((p) => p.errors) },
                    ]} />
                )}
            </Panel>
            <Panel icon={<Route className="size-4" />} title="Rutas más usadas">
                {routes.length === 0 ? <Empty>Sin peticiones en este periodo.</Empty> : (
                    <ul className="divide-y">
                        {routes.map((r) => (
                            <li key={r.method + r.route} className="flex items-start justify-between gap-4 py-2.5 text-sm">
                                <span className="grid min-w-0 gap-0.5">
                                    <span className="break-all font-mono text-xs">{r.method} {r.route}</span>
                                    <span className="text-xs text-muted-foreground">
                                        El 95 % en menos de {num(r.p95Ms)} ms
                                        {r.errors4xx + r.errors5xx > 0 && <span className="text-destructive"> · {num(r.errors4xx + r.errors5xx)} con error</span>}
                                    </span>
                                </span>
                                <span className="shrink-0 tabular-nums">{num(r.requests)}</span>
                            </li>
                        ))}
                    </ul>
                )}
            </Panel>
        </div>
    );
}

function Requests({ period }: { period: ObservabilityPeriod }) {
    const [filter, setFilter] = useState<Filter>('all');
    return (
        <div className="grid gap-3">
            <div className="justify-self-start"><Segmented label="Resultado" value={filter} options={FILTERS} onChange={setFilter} format={(f) => FILTER_LABEL[f]} /></div>
            <RequestList key={filter} query={{ period, ...(filter === 'all' ? {} : { minStatus: filter }) }} />
        </div>
    );
}

/** Paginada hacia atrás por id: la primera página la trae `useApi` y las siguientes se añaden. */
function RequestList({ query }: { query: Record<string, string> }) {
    const path = `${BASE}/requests`;
    const first = useApi<RequestLogPage>(path, query);
    const [more, setMore] = useState<RequestLogPage | null>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const items = [...(first.data?.items ?? []), ...(more?.items ?? [])];
    const next = more ? more.nextBefore : first.data?.nextBefore ?? null;

    const loadMore = async () => {
        setBusy(true); setError(null);
        try {
            const page = await api.get<RequestLogPage>(path, { ...query, before: next });
            setMore({ items: [...(more?.items ?? []), ...page.items], nextBefore: page.nextBefore });
        } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
    };

    return (
        <QueryState loading={first.loading} error={first.error} onRetry={first.reload}>
            {items.length === 0 ? <Empty>Sin peticiones con este filtro.</Empty> : (
                <ul className="glass divide-y">
                    {items.map((r) => (
                        <li key={r.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3 text-sm">
                            <Status value={r.status} />
                            <span className="min-w-0 flex-1 basis-60 break-all font-mono text-xs">{r.method} {r.route}</span>
                            <span className="text-xs tabular-nums text-muted-foreground">{num(r.durationMs)} ms</span>
                            <time className="text-xs text-muted-foreground" dateTime={r.createdAt} title={`X-Request-Id: ${r.requestId}`}>{dateTime(r.createdAt)}</time>
                        </li>
                    ))}
                </ul>
            )}
            {error && <Alert variant="destructive">{error}</Alert>}
            {next !== null && <Button variant="outline" className="justify-self-center" disabled={busy} onClick={() => void loadMore()}>{busy ? 'Cargando…' : 'Ver más'}</Button>}
        </QueryState>
    );
}

const Status = ({ value }: { value: number }) => (
    <Badge variant="outline" className={cn('border-transparent tabular-nums', value >= 500 ? 'bg-destructive/10 text-destructive' : value >= 400 ? 'bg-warning/20 text-foreground' : 'bg-success/15 text-success')}>{value}</Badge>
);
