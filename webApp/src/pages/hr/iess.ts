import { api } from '@/lib/api';
import { currentPeriod } from '@/lib/format';
import type { Act, FieldDef, Row } from '@/pages/erp/engine';
import { download } from '@/pages/erp/modules';

const code = (name: string, label: string): FieldDef => ({ name, label, optional: true });

/** Archivos planos de novedades del IESS. El backend indica qué códigos faltan según la novedad y a quién omitió. */
export const iessBatch: Act = {
    label: 'Generar archivo IESS',
    description: 'Completa solo los códigos de la novedad elegida, según los anexos del IESS.',
    fields: [
        { name: 'movement', label: 'Novedad', type: 'select', options: [['MSU', 'Cambios de sueldo'], ['ENT', 'Avisos de entrada'], ['SAL', 'Avisos de salida'], ['INS', 'Valores extras'], ['PFM', 'Fondos de reserva']] },
        { name: 'period', label: 'Período', type: 'month', initial: currentPeriod() },
        { name: 'ruc', label: 'RUC' }, { name: 'branch', label: 'Sucursal', initial: '0001' },
        code('workday', 'Entrada: código de jornada'), code('insurance', 'Entrada: código de seguro'), code('employerType', 'Entrada: tipo de empleador'), code('relation', 'Entrada: relación de trabajo'), code('paymentOrigin', 'Entrada: origen de pago'),
        { name: 'sectors', label: 'Entrada: códigos sectoriales', type: 'lines', optional: true, fields: [{ name: 'id', label: 'Colaborador', type: 'select', source: { path: 'api/v1/hr/employees?limit=200', label: (r: Row) => `${r.firstName} ${r.lastName}` } }, { name: 'code', label: 'Código de 13 dígitos' }] },
        { name: 'causes', label: 'Salida: causa por tipo de salida', type: 'lines', optional: true, fields: [{ name: 'id', label: 'Tipo de salida', type: 'select', source: { path: 'api/v1/hr/offboarding/types?includeInactive=true', label: (r: Row) => r.name } }, { name: 'code', label: 'Causa' }] },
        code('extraCause', 'Valores extras: causa'),
    ],
    run: async (v) => {
        const map = (rows: Row[]) => Object.fromEntries(rows.map((r) => [r.id, String(r.code).toUpperCase()]));
        const { movement, period, ruc, branch, workday, insurance, employerType, relation, paymentOrigin, extraCause } = v;
        const f = await api.post<Row>(`api/v1/hr/payroll/iess/${movement}?period=${period}`, {
            ruc, branch, extraCause,
            entry: movement === 'ENT' ? { workday: workday ?? '', insurance: insurance ?? '', employerType: employerType ?? '', relation: relation ?? '', paymentOrigin: paymentOrigin ?? '' } : undefined,
            sectorCodes: map(v.sectors), exitCauses: map(v.causes),
        });
        if (f.records > 0) download(f.fileName, f.content);
        return [`${f.records} registros${f.records > 0 ? ` en ${f.fileName}` : ''}`, ...f.omitted.map((o: Row) => `${o.name}: ${o.reason}`)].join('\n');
    },
};
