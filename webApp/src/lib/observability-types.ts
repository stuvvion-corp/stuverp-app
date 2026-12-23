/** Contratos de `api/v1/observability` del ERP (solo OWNER). Solo metadatos: nunca cuerpos ni direcciones IP. */
export type ObservabilityPeriod = '24h' | '7d' | '30d';
export type RequestTotals = { requests: number; errors4xx: number; errors5xx: number; users: number; p50Ms: number; p95Ms: number };
export type ObservabilityOverview = {
    period: ObservabilityPeriod;
    from: string;
    totals: RequestTotals;
    previous: RequestTotals;
    series: Array<{ at: string; requests: number; errors: number }>;
    routes: Array<{ method: string; route: string; requests: number; errors4xx: number; errors5xx: number; p95Ms: number }>;
};
export type RequestLog = { id: number; requestId: string; method: string; route: string; status: number; durationMs: number; userId: string | null; createdAt: string };
export type RequestLogPage = { items: RequestLog[]; nextBefore: number | null };
