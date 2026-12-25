import { StatusBadge } from '@/components/shared/status-badge';
import { api } from '@/lib/api';
import { date, localDate, money } from '@/lib/format';
import type { Act, FieldDef, Lookups, Resource, Row } from './engine';

/** Descripción de los módulos del ERP (`/api/v1/...`). Los códigos entre paréntesis son permisos `ErpPermission`. */
export type ErpModule = { id: string; title: string; anyOf: string[]; resources: Resource[] };

const BASE = 'api/v1';
const GL = 'api/v1/gl';
const id = (x: string) => encodeURIComponent(x);
const named = (lk: Lookups, list: string, key: string, field = 'name') => lk[list]?.find((r) => r.id === key)?.[field] ?? key?.slice(0, 8);
const badge = (v: string) => <StatusBadge value={v} />;

const post = (path: (row: Row) => string) => (values: Row, row: Row) => api.post(path(row), values);
const put = (path: (row: Row) => string) => (values: Row, row: Row) => api.put(path(row), values);
const bare = (path: (row: Row) => string) => (_: Row, row: Row) => api.postEmpty(path(row));
const create = (label: string, perm: string, path: string, fields: FieldDef[]): Act => ({ label, perm, fields, run: post(() => path) });
/** Lista estática calculada por el backend como objeto: una fila por campo. */
const figures = (labels: Array<[string, string]>) => (data: unknown): Row[] => labels.map(([k, label]) => ({ id: k, label, value: (data as Row)[k] }));

const text = (name: string, label: string, extra: Partial<FieldDef> = {}): FieldDef => ({ name, label, ...extra });
const decimal = (name: string, label: string, extra: Partial<FieldDef> = {}): FieldDef => ({ name, label, type: 'decimal', ...extra });
const day = (name: string, label: string, offset = 0, extra: Partial<FieldDef> = {}): FieldDef => ({ name, label, type: 'date', initial: localDate(offset), ...extra });
const choose = (name: string, label: string, options: Array<[string, string]>, extra: Partial<FieldDef> = {}): FieldDef => ({ name, label, type: 'select', options, ...extra });
const lines = (name: string, label: string, fields: FieldDef[], extra: Partial<FieldDef> = {}): FieldDef => ({ name, label, type: 'lines', fields, ...extra });
const from = (name: string, label: string, path: string, show: (r: Row) => string, extra: Partial<FieldDef> = {}, filter?: (r: Row) => boolean): FieldDef =>
    ({ name, label, type: 'select', source: { path, label: show, filter }, ...extra });

const itemField = (name = 'itemId', label = 'Ítem') => from(name, label, `${BASE}/inventory/items`, (r) => `${r.sku} · ${r.name}`);
const supplierField = from('supplierId', 'Proveedor', `${BASE}/purchasing/suppliers`, (r) => r.name);
const customerField = (extra: Partial<FieldDef> = {}) => from('customerId', 'Cliente', `${BASE}/receivables/customers`, (r) => r.name, extra);
const warehouseField = (extra: Partial<FieldDef> = {}) => from('warehouseId', 'Bodega', `${BASE}/inventory/warehouses`, (r) => r.name, extra);
const items = { items: `${BASE}/inventory/items` };
const soLines = lines('lines', 'Productos', [itemField(), decimal('quantity', 'Cantidad'), decimal('unitPrice', 'Precio unitario'), decimal('vatRate', 'IVA %', { initial: '15' })]);
const payment = [decimal('amount', 'Valor'), day('date', 'Fecha'), text('reference', 'Referencia', { optional: true })];
const yearMonth: FieldDef = { name: 'period', label: 'Mes', type: 'month', initial: localDate(-28).slice(0, 7) };
const ym = (f: Row) => String(f.period).split('-').map(Number).join('/');

/** Descarga en el navegador un archivo de texto generado por el backend. */
export function download(name: string, content: string) {
    const url = URL.createObjectURL(new Blob([content], { type: 'text/plain;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url; a.download = name; a.click();
    URL.revokeObjectURL(url);
}

// ---------------- Aprobaciones ----------------
const approvals: Resource = {
    title: 'Esperan tu decisión', path: () => `${BASE}/approvals/inbox`,
    columns: [['Solicitud', (r) => r.description], ['Valor', (r) => money(r.amount)], ['Creada', (r) => date(r.createdAt?.slice(0, 10))]],
    actions: [
        { label: 'Aprobar', run: (_, r) => api.post(`${BASE}/approvals/${id(r.id)}/approve`, {}) },
        { label: 'Rechazar', destructive: true, fields: [text('comment', 'Motivo', { type: 'textarea' })], run: post((r) => `${BASE}/approvals/${id(r.id)}/reject`) },
    ],
};

// ---------------- Ventas ----------------
const salesOrders: Resource = {
    title: 'Pedidos y cotizaciones', perm: 'AR_READ', path: () => `${BASE}/sales/orders`, lookups: { customers: `${BASE}/receivables/customers`, ...items },
    columns: [['N.º', (r) => r.number], ['Cliente', (r, lk) => named(lk, 'customers', r.customerId)], ['Fecha', (r) => date(r.date)], ['Total', (r) => money(r.total)], ['Estado', (r) => badge(r.status)]],
    create: [{
        label: 'Nueva cotización', perm: 'AR_WRITE', fields: [customerField(), day('date', 'Fecha'), day('validUntil', 'Válida hasta', 15), soLines],
        run: post(() => `${BASE}/sales/orders`),
    }],
    actions: [
        { label: 'Confirmar', perm: 'AR_WRITE', show: (r) => r.status === 'QUOTE', run: bare((r) => `${BASE}/sales/orders/${id(r.id)}/confirm`) },
        {
            label: 'Entregar', perm: 'INV_WRITE', show: (r) => r.status === 'CONFIRMED' || r.status === 'PARTIAL',
            description: 'Se entrega todo lo pendiente desde la bodega elegida.', fields: [warehouseField(), day('date', 'Fecha')],
            // La referencia sale de lo ya entregado: reintentar tras un corte de red no duplica la entrega.
            run: (v, r) => api.post(`${BASE}/sales/orders/${id(r.id)}/deliveries`, {
                ...v, ref: `WEB-${r.number}-${r.lines.map((l: Row) => l.deliveredQty).join('-')}`.slice(0, 40),
                lines: r.lines.filter((l: Row) => Number(l.pending) > 0).map((l: Row) => ({ lineNo: l.lineNo, quantity: l.pending })),
            }),
        },
        { label: 'Facturar', perm: 'AR_WRITE', show: (r) => !r.invoiceId && !['QUOTE', 'CANCELLED'].includes(r.status), description: 'Registra en cartera la factura electrónica ya emitida.', fields: [text('number', 'Número (001-001-000000001)'), day('date', 'Fecha')], run: post((r) => `${BASE}/sales/orders/${id(r.id)}/invoice`) },
        { label: 'Anular', perm: 'AR_WRITE', destructive: true, show: (r) => !r.invoiceId && ['QUOTE', 'CONFIRMED'].includes(r.status), run: bare((r) => `${BASE}/sales/orders/${id(r.id)}/cancel`) },
    ],
};
const customers: Resource = {
    title: 'Clientes', perm: 'AR_READ', path: () => `${BASE}/receivables/customers`,
    columns: [['Nombre', (r) => r.name], ['Identificación', (r) => r.identification], ['Correo', (r) => r.email ?? '—']],
    create: [create('Nuevo cliente', 'AR_WRITE', `${BASE}/receivables/customers`, [choose('idType', 'Tipo', [['04', 'RUC'], ['05', 'Cédula'], ['06', 'Pasaporte']]), text('identification', 'Identificación'), text('name', 'Nombre'), text('email', 'Correo', { optional: true }), { name: 'creditDays', label: 'Días de crédito', type: 'int', initial: '0' }])],
};
const salesInvoices: Resource = {
    title: 'Facturas por cobrar', perm: 'AR_READ', path: () => `${BASE}/receivables/invoices?openOnly=true`, lookups: { customers: `${BASE}/receivables/customers` },
    columns: [['Número', (r) => r.number], ['Cliente', (r, lk) => named(lk, 'customers', r.customerId)], ['Emisión', (r) => date(r.issueDate)], ['Total', (r) => money(r.total)], ['Pendiente', (r) => money(r.outstanding)]],
    actions: [{ label: 'Cobrar', perm: 'AR_COLLECT', fields: payment, run: post((r) => `${BASE}/receivables/invoices/${id(r.id)}/receipts`) }],
};

// ---------------- Compras ----------------
const quotes = (req: Row): Resource => ({
    title: `Cotizaciones de la requisición ${req.number}`, path: () => `${BASE}/purchasing/requisitions/${id(req.id)}/quotes`,
    rows: (data) => (data as Row[]).map((c) => ({ ...c, id: c.quote.id })),
    lookups: { suppliers: `${BASE}/purchasing/suppliers` },
    columns: [['Proveedor', (r, lk) => named(lk, 'suppliers', r.quote.supplierId)], ['Total', (r) => money(r.total)], ['Entrega', (r) => `${r.quote.deliveryDays} días`], ['Nota', (r) => (r.expired ? 'Vencida' : r.cheapest ? 'Más barata' : '')]],
    create: req.status === 'APPROVED' ? [{
        label: 'Agregar cotización', perm: 'PUR_WRITE',
        fields: [supplierField, text('reference', 'Referencia'), { name: 'deliveryDays', label: 'Días de entrega', type: 'int', initial: '7' }, day('validUntil', 'Válida hasta', 15),
            ...req.lines.map((l: Row) => decimal(`cost${l.lineNo}`, `Precio unitario línea ${l.lineNo} (cantidad ${l.quantity})`))],
        run: (v) => api.post(`${BASE}/purchasing/requisitions/${id(req.id)}/quotes`, {
            supplierId: v.supplierId, reference: v.reference, deliveryDays: v.deliveryDays, validUntil: v.validUntil,
            lines: req.lines.map((l: Row) => ({ lineNo: l.lineNo, unitCost: v[`cost${l.lineNo}`] })),
        }),
    }] : [],
    actions: req.status === 'APPROVED' ? [{
        label: 'Elegir', perm: 'PUR_WRITE', show: (r) => !r.expired, description: 'Se crea una orden de compra en borrador.',
        fields: (r) => [text('justification', 'Por qué no la más barata', { type: 'textarea', optional: r.cheapest })],
        run: (v, r) => api.post(`${BASE}/purchasing/requisitions/${id(req.id)}/award`, { quoteId: r.id, ...v }),
    }] : [],
});
const requisitions: Resource = {
    title: 'Requisiciones', perm: 'PUR_READ', path: () => `${BASE}/purchasing/requisitions`,
    columns: [['N.º', (r) => r.number], ['Motivo', (r) => r.reason], ['Líneas', (r) => r.lines.length], ['Estado', (r) => badge(r.status)]],
    create: [create('Nueva requisición', 'WF_SUBMIT', `${BASE}/purchasing/requisitions`, [text('reason', 'Motivo', { type: 'textarea' }), lines('lines', 'Productos', [itemField(), decimal('quantity', 'Cantidad')])])],
    actions: [
        { label: 'Aprobar', perm: 'PUR_APPROVE', show: (r) => r.status === 'PENDING', run: bare((r) => `${BASE}/purchasing/requisitions/${id(r.id)}/approve`) },
        { label: 'Rechazar', perm: 'PUR_APPROVE', destructive: true, show: (r) => r.status === 'PENDING', run: bare((r) => `${BASE}/purchasing/requisitions/${id(r.id)}/reject`) },
    ],
    detail: (r) => [quotes(r)],
};
const pendingPo = (order: Row): Row[] => order.lines.filter((l: Row) => Number(l.pending) > 0);
const purchaseOrders: Resource = {
    title: 'Órdenes de compra', perm: 'PUR_READ', path: () => `${BASE}/purchasing/orders`, lookups: { suppliers: `${BASE}/purchasing/suppliers` },
    columns: [['N.º', (r) => r.number], ['Proveedor', (r, lk) => named(lk, 'suppliers', r.supplierId)], ['Fecha', (r) => date(r.date)], ['Total', (r) => money(r.total)], ['Estado', (r) => badge(r.status)]],
    create: [create('Nueva orden', 'PUR_WRITE', `${BASE}/purchasing/orders`, [supplierField, day('date', 'Fecha'), lines('lines', 'Productos', [itemField(), decimal('quantity', 'Cantidad'), decimal('unitCost', 'Costo unitario')])])],
    actions: [
        { label: 'Aprobar', perm: 'PUR_APPROVE', show: (r) => r.status === 'DRAFT', run: bare((r) => `${BASE}/purchasing/orders/${id(r.id)}/approve`) },
        {
            label: 'Recibir', perm: 'PUR_RECEIVE', show: (r) => (r.status === 'APPROVED' || r.status === 'PARTIAL') && pendingPo(r).length > 0,
            description: 'Ingresa a bodega todo lo pendiente de la orden. El lote solo aplica a productos con control por lote o serie.',
            fields: (r) => [warehouseField(), day('date', 'Fecha'), ...pendingPo(r).flatMap((l: Row): FieldDef[] => [
                text(`lot${l.lineNo}`, `Lote de la línea ${l.lineNo}`, { optional: true }), { name: `exp${l.lineNo}`, label: `Caducidad de la línea ${l.lineNo}`, type: 'date', optional: true }])],
            // La referencia sale de lo ya recibido: reintentar tras un corte de red no duplica el ingreso.
            run: (v, r) => api.post(`${BASE}/purchasing/orders/${id(r.id)}/receipts`, {
                warehouseId: v.warehouseId, date: v.date, ref: `WEB-${r.number}-${r.lines.map((l: Row) => l.receivedQty).join('-')}`.slice(0, 60),
                lines: pendingPo(r).map((l: Row) => ({
                    lineNo: l.lineNo, quantity: l.pending,
                    lots: v[`lot${l.lineNo}`] ? [{ code: v[`lot${l.lineNo}`], quantity: l.pending, expiry: v[`exp${l.lineNo}`] }] : [],
                })),
            }),
        },
        { label: 'Anular', perm: 'PUR_WRITE', destructive: true, show: (r) => r.status === 'DRAFT', run: bare((r) => `${BASE}/purchasing/orders/${id(r.id)}/cancel`) },
    ],
};
const suppliers: Resource = {
    title: 'Proveedores', perm: 'PUR_READ', path: () => `${BASE}/purchasing/suppliers`,
    columns: [['Nombre', (r) => r.name], ['RUC', (r) => r.ruc], ['Correo', (r) => r.email ?? '—']],
    create: [create('Nuevo proveedor', 'PUR_WRITE', `${BASE}/purchasing/suppliers`, [text('ruc', 'RUC'), text('name', 'Nombre'), text('email', 'Correo', { optional: true }), { name: 'paymentDays', label: 'Días de pago', type: 'int', initial: '30' }])],
};
const bills: Resource = {
    title: 'Facturas de proveedor por pagar', perm: 'PUR_READ', path: () => `${BASE}/purchasing/bills?openOnly=true`, lookups: { suppliers: `${BASE}/purchasing/suppliers` },
    columns: [['Número', (r) => r.number], ['Proveedor', (r, lk) => named(lk, 'suppliers', r.supplierId)], ['Vence', (r) => date(r.dueDate)], ['Total', (r) => money(r.total)], ['Pendiente', (r) => money(r.outstanding)]],
    create: [create('Registrar factura', 'PUR_WRITE', `${BASE}/purchasing/bills`, [
        supplierField, from('orderId', 'Orden de compra', `${BASE}/purchasing/orders`, (r) => `N.º ${r.number} · ${money(r.total)}`, { optional: true }),
        text('number', 'Número (001-001-000000001)'), day('billDate', 'Fecha'), decimal('subtotal', 'Subtotal'), decimal('tax', 'IVA'),
        text('expenseAccountCode', 'Cuenta de gasto (obligatoria sin orden)', { optional: true })])],
    actions: [{ label: 'Pagar', perm: 'PUR_PAY', fields: payment, run: post((r) => `${BASE}/purchasing/bills/${id(r.id)}/payments`) }],
};
const replenishment: Resource = {
    title: 'Reposición sugerida', perm: 'PUR_READ', path: () => `${BASE}/purchasing/replenishment`,
    rows: (data) => (data as Row[]).map((r) => ({ id: r.itemId, ...r })),
    columns: [['Producto', (r) => `${r.sku} · ${r.name}`], ['Existencia', (r) => r.onHand], ['Pedido', (r) => r.onOrder], ['Sugerido', (r) => r.quantity]],
    create: [{ label: 'Generar órdenes', perm: 'PUR_WRITE', description: 'Crea órdenes en borrador que otra persona debe aprobar.', run: () => api.postEmpty(`${BASE}/purchasing/replenishment?date=${localDate()}`) }],
};

// ---------------- Documentos SRI ----------------
const documents: Resource = {
    title: 'Comprobantes electrónicos recibidos', path: () => `${BASE}/intake/inbox`,
    columns: [['Archivo', (r) => r.fileName], ['Tipo', (r) => r.kind], ['Estado', (r) => badge(r.status)], ['Detalle', (r) => r.detail ?? '—']],
    create: [{
        label: 'Cargar XML', fields: [{ name: 'items', label: 'Archivos XML del SRI', type: 'file' }],
        run: async (v) => {
            const out = await api.post<Row[]>(`${BASE}/intake/inbox`, { items: v.items });
            return out.map((o) => `${o.fileName}: ${o.detail ?? o.status}`).join('\n');
        },
    }],
};

// ---------------- Inventario y producción ----------------
const stockItems: Resource = {
    title: 'Productos', perm: 'INV_READ', path: () => `${BASE}/inventory/items`,
    columns: [['SKU', (r) => r.sku], ['Nombre', (r) => r.name], ['Unidad', (r) => r.unit], ['Mínimo', (r) => r.minStock]],
    create: [create('Nuevo producto', 'INV_WRITE', `${BASE}/inventory/items`, [text('sku', 'SKU'), text('name', 'Nombre'), text('unit', 'Unidad', { initial: 'UND' }), decimal('minStock', 'Stock mínimo', { initial: '0' }), choose('tracking', 'Control', [['NONE', 'Sin control'], ['LOT', 'Por lote'], ['SERIAL', 'Por serie']], { initial: 'NONE' })])],
};
const lowStock: Resource = {
    title: 'Bajo mínimo', perm: 'INV_READ', path: () => `${BASE}/inventory/stock/low`,
    rows: (data) => (data as Row[]).map((r) => ({ ...r, id: `${r.item.id}-${r.warehouse.id}` })),
    columns: [['Producto', (r) => `${r.item.sku} · ${r.item.name}`], ['Bodega', (r) => r.warehouse.name], ['Existencia', (r) => r.quantity], ['Mínimo', (r) => r.item.minStock]],
};
const expiringLots: Resource = {
    title: 'Lotes por vencer (60 días)', perm: 'INV_READ', path: () => `${BASE}/inventory/lots/expiring?days=60`, lookups: items,
    rows: (data) => (data as Row[]).map((b) => ({ ...b, id: b.lot.id })),
    columns: [['Lote', (r) => r.lot.code], ['Producto', (r, lk) => named(lk, 'items', r.lot.itemId)], ['Vence', (r) => date(r.lot.expiry)], ['Cantidad', (r) => r.quantity], ['Estado', (r) => (r.lot.blocked ? 'Bloqueado' : 'Disponible')]],
    detail: (lot) => [{
        title: `Movimientos del lote ${lot.lot.code}`, path: () => `${BASE}/inventory/lots/${id(lot.id)}/trace`,
        rows: (data) => (data as Row[]).map((m) => ({ ...m, id: m.movementId })),
        columns: [['N.º', (r) => r.number], ['Fecha', (r) => date(r.date)], ['Referencia', (r) => r.reference ?? r.type], ['Cantidad', (r) => r.quantity]],
    }],
};
const warehouses: Resource = {
    title: 'Bodegas', perm: 'INV_READ', path: () => `${BASE}/inventory/warehouses`,
    columns: [['Código', (r) => r.code], ['Nombre', (r) => r.name]],
    create: [create('Nueva bodega', 'INV_WRITE', `${BASE}/inventory/warehouses`, [text('code', 'Código'), text('name', 'Nombre')])],
};
const boms: Resource = {
    title: 'Recetas', perm: 'MFG_READ', path: () => `${BASE}/manufacturing/boms`, lookups: items,
    columns: [['Nombre', (r) => r.name], ['Producto', (r, lk) => named(lk, 'items', r.itemId)], ['Produce', (r) => r.outputQty], ['Componentes', (r) => r.lines.length]],
    create: [create('Nueva receta', 'MFG_WRITE', `${BASE}/manufacturing/boms`, [text('name', 'Nombre'), itemField('itemId', 'Producto terminado'), decimal('outputQty', 'Cantidad que produce', { initial: '1' }), lines('lines', 'Componentes', [itemField(), decimal('quantity', 'Cantidad'), decimal('scrapPct', 'Merma %', { initial: '0' })])])],
};
const productionOrders: Resource = {
    title: 'Órdenes de producción', perm: 'MFG_READ', path: () => `${BASE}/manufacturing/orders`, lookups: { boms: `${BASE}/manufacturing/boms` },
    columns: [['N.º', (r) => r.number], ['Receta', (r, lk) => named(lk, 'boms', r.bomId)], ['Producido', (r) => `${r.produced} de ${r.quantity}`], ['Entrega', (r) => date(r.dueDate)], ['Estado', (r) => badge(r.status)]],
    create: [create('Planificar orden', 'MFG_WRITE', `${BASE}/manufacturing/orders`, [from('bomId', 'Receta', `${BASE}/manufacturing/boms`, (r) => r.name), decimal('quantity', 'Cantidad'), day('dueDate', 'Fecha de entrega', 7)])],
    actions: [
        { label: 'Liberar', perm: 'MFG_WRITE', show: (r) => r.status === 'PLANNED', run: bare((r) => `${BASE}/manufacturing/orders/${id(r.id)}/release`) },
        {
            label: 'Reportar', perm: 'MFG_WRITE', show: (r) => r.status === 'RELEASED' || r.status === 'IN_PROGRESS',
            fields: [warehouseField(), decimal('quantity', 'Cantidad producida'), day('date', 'Fecha'), decimal('conversionCost', 'Costo de conversión', { initial: '0' }), text('absorptionAccount', 'Cuenta de absorción', { optional: true })],
            run: (v, r) => api.post(`${BASE}/manufacturing/orders/${id(r.id)}/reports`, { ...v, ref: `WEB-${r.produced}` }),
        },
    ],
};

// ---------------- Contabilidad ----------------
const balance: Resource = {
    title: 'Balance general', perm: 'GL_READ', filters: [day('date', 'Al')], path: (f) => `${GL}/reports/balance-sheet?date=${f.date}`,
    rows: figures([['assets', 'Activos'], ['liabilities', 'Pasivos'], ['equity', 'Patrimonio'], ['currentResult', 'Resultado del ejercicio']]),
    columns: [['Cuenta', (r) => r.label], ['Valor', (r) => money(r.value)]],
};
const income: Resource = {
    title: 'Estado de resultados', perm: 'GL_READ', filters: [{ name: 'from', label: 'Desde', type: 'date', initial: `${new Date().getFullYear()}-01-01` }, day('to', 'Hasta')],
    path: (f) => `${GL}/reports/income-statement?from=${f.from}&to=${f.to}`,
    rows: figures([['revenue', 'Ingresos'], ['expenses', 'Gastos'], ['netIncome', 'Resultado']]),
    columns: [['Concepto', (r) => r.label], ['Valor', (r) => money(r.value)]],
    create: [{
        label: 'Cierre anual', perm: 'GL_CLOSE', destructive: true, description: 'El cierre del ejercicio no se puede repetir.',
        fields: [{ name: 'year', label: 'Año a cerrar', type: 'int', initial: String(new Date().getFullYear() - 1) }],
        run: async (v) => { const e = await api.postEmpty<Row>(`${GL}/years/${v.year}/close`); return `Asiento de cierre N.º ${e.number}`; },
    }],
};
const accounts: Resource = {
    title: 'Plan de cuentas', perm: 'GL_READ', path: () => `${GL}/accounts`,
    columns: [['Código', (r) => r.code], ['Nombre', (r) => r.name], ['Tipo', (r) => r.type]],
    create: [{ label: 'Crear plan de cuentas base', perm: 'GL_WRITE', description: 'Sin plan de cuentas las operaciones no generan asientos. Las cuentas que ya existen no se tocan.', run: async () => { const r = await api.postEmpty<Row>(`${GL}/accounts/seed`); return `Cuentas creadas: ${r.created}`; } }],
};

// ---------------- Empresa ----------------
const companies: Resource = {
    title: 'Empresas (razón social y RUC)', path: () => `${BASE}/org/entities`,
    columns: [['Código', (r) => r.code], ['Razón social', (r) => r.legalName], ['RUC', (r) => r.taxId], ['Estado', (r) => badge(r.active ? 'ACTIVE' : 'SUSPENDED')]],
    create: [create('Registrar empresa', 'ORG_WRITE', `${BASE}/org/entities`, [text('code', 'Código'), text('legalName', 'Razón social'), text('taxId', 'RUC'), text('countryCode', 'País', { initial: 'EC' }), text('currency', 'Moneda', { initial: 'USD' })])],
};
const assets: Resource = {
    title: 'Activos fijos', perm: 'FA_READ', path: () => `${BASE}/fixed-assets`,
    columns: [['Código', (r) => r.code], ['Nombre', (r) => r.name], ['Costo', (r) => money(r.cost)], ['Valor en libros', (r) => money(r.bookValue)], ['Estado', (r) => badge(r.status)]],
    create: [{ label: 'Depreciar mes', perm: 'FA_DEPRECIATE', fields: [yearMonth], run: async (v) => { await api.postEmpty(`${BASE}/fixed-assets/depreciation/${ym(v)}`); return 'Depreciación registrada'; } }],
};
const budgets: Resource = {
    title: 'Presupuestos', perm: 'BUD_READ', path: () => `${BASE}/budgets`,
    columns: [['Nombre', (r) => r.name], ['Año', (r) => r.year], ['Estado', (r) => badge(r.status)]],
    create: [create('Nuevo presupuesto', 'BUD_WRITE', `${BASE}/budgets`, [text('name', 'Nombre'), { name: 'year', label: 'Año', type: 'int', initial: String(new Date().getFullYear()) }, lines('lines', 'Partidas', [text('accountCode', 'Cuenta'), { name: 'month', label: 'Mes (1 a 12)', type: 'int' }, decimal('amount', 'Valor')])])],
    actions: [{ label: 'Aprobar', perm: 'BUD_APPROVE', show: (r) => r.status === 'DRAFT', run: bare((r) => `${BASE}/budgets/${id(r.id)}/approve`) }],
};
const banks: Resource = {
    title: 'Cuentas bancarias', perm: 'BANK_READ', path: () => `${BASE}/bank/accounts`,
    columns: [['Nombre', (r) => r.name], ['Banco', (r) => r.bankName], ['Cuenta', (r) => `…${r.numberLast4}`], ['Saldo inicial', (r) => money(r.openingBalance)]],
};

// ---------------- CRM ----------------
const STAGES: Array<[string, string]> = [['NEW', 'Nueva'], ['QUALIFIED', 'Calificada'], ['PROPOSAL', 'Propuesta'], ['WON', 'Ganada'], ['LOST', 'Perdida']];
const closed = (r: Row) => r.stage === 'WON' || r.stage === 'LOST';
const opportunities: Resource = {
    title: 'Oportunidades', path: () => `${BASE}/crm/opportunities`,
    columns: [['Título', (r) => r.title], ['Contacto', (r) => r.contactName ?? '—'], ['Monto', (r) => money(r.amount)], ['Etapa', (r) => STAGES.find(([k]) => k === r.stage)?.[1] ?? r.stage]],
    create: [create('Nueva oportunidad', 'AR_WRITE', `${BASE}/crm/opportunities`, [text('title', 'Título'), customerField({ optional: true }), text('contactName', 'Contacto', { optional: true }), text('contactEmail', 'Correo', { optional: true }), decimal('amount', 'Monto estimado')])],
    actions: [
        { label: 'Etapa', perm: 'AR_WRITE', show: (r) => !closed(r), fields: [choose('stage', 'Etapa', STAGES), text('lostReason', 'Motivo de la pérdida', { optional: true })], run: put((r) => `${BASE}/crm/opportunities/${id(r.id)}/stage`) },
        { label: 'Cotizar', perm: 'AR_WRITE', show: (r) => !closed(r) && !r.orderId, fields: (r) => [...(r.customerId ? [] : [customerField()]), day('validUntil', 'Válida hasta', 15), soLines], run: post((r) => `${BASE}/crm/opportunities/${id(r.id)}/quote`) },
    ],
    detail: (o) => [{
        title: `Actividades de ${o.title}`, path: () => `${BASE}/crm/opportunities/${id(o.id)}/activities`,
        columns: [['Detalle', (r) => r.note], ['Seguimiento', (r) => date(r.dueDate)], ['Hecha', (r) => (r.doneAt ? 'Sí' : 'No')]],
        create: [create('Nueva actividad', 'AR_WRITE', `${BASE}/crm/opportunities/${id(o.id)}/activities`, [choose('type', 'Tipo', [['CALL', 'Llamada'], ['EMAIL', 'Correo'], ['MEETING', 'Reunión'], ['TASK', 'Tarea'], ['NOTE', 'Nota']]), text('note', 'Detalle', { type: 'textarea' }), { name: 'dueDate', label: 'Fecha de seguimiento', type: 'date', optional: true }])],
        actions: [{ label: 'Completar', perm: 'AR_WRITE', show: (r) => !r.doneAt && r.dueDate, run: bare((r) => `${BASE}/crm/activities/${id(r.id)}/done`) }],
    }],
};
const pipeline: Resource = {
    title: 'Embudo', path: () => `${BASE}/crm/pipeline`,
    rows: (data) => (data as Row[]).map((r) => ({ id: r.stage, ...r })),
    columns: [['Etapa', (r) => STAGES.find(([k]) => k === r.stage)?.[1]], ['Cantidad', (r) => r.count], ['Monto', (r) => money(r.amount)], ['Ponderado', (r) => money(r.weighted)]],
};

// ---------------- Proyectos ----------------
const projectStatus: Array<[string, string]> = [['PLANNED', 'Planificado'], ['ACTIVE', 'Activo'], ['ON_HOLD', 'En pausa'], ['CLOSED', 'Cerrado']];
const taskStatus: Array<[string, string]> = [['TODO', 'Por hacer'], ['DOING', 'En curso'], ['DONE', 'Terminada']];
const projects: Resource = {
    title: 'Proyectos', path: () => `${BASE}/projects`,
    columns: [['Proyecto', (r) => `${r.code} · ${r.name}`], ['Inicio', (r) => date(r.startDate)], ['Presupuesto', (r) => money(r.budget)], ['Estado', (r) => projectStatus.find(([k]) => k === r.status)?.[1]]],
    create: [create('Nuevo proyecto', 'PRJ_WRITE', `${BASE}/projects`, [text('code', 'Código'), text('name', 'Nombre'), day('startDate', 'Inicio'), decimal('budget', 'Presupuesto'), decimal('hourlyCost', 'Costo por hora', { initial: '0' })])],
    actions: [{ label: 'Estado', perm: 'PRJ_WRITE', fields: [choose('status', 'Estado', projectStatus)], run: put((r) => `${BASE}/projects/${id(r.id)}/status`) }],
    detail: (p) => [{
        title: `Resumen de ${p.name}`, path: () => `${BASE}/projects/${id(p.id)}`,
        rows: (data) => figures([['progress', 'Avance %'], ['hours', 'Horas'], ['totalCost', 'Costo total'], ['remainingBudget', 'Disponible'], ['overdueTasks', 'Tareas vencidas']])((data as Row).summary),
        columns: [['Indicador', (r) => r.label], ['Valor', (r) => (r.id === 'totalCost' || r.id === 'remainingBudget' ? money(r.value) : r.value)]],
    }, {
        title: 'Tareas', path: () => `${BASE}/projects/${id(p.id)}`, rows: (data) => (data as Row).tasks,
        columns: [['Tarea', (r) => r.title], ['Vence', (r) => date(r.dueDate)], ['Horas', (r) => `${r.loggedHours} de ${r.estimatedHours}`], ['Estado', (r) => taskStatus.find(([k]) => k === r.status)?.[1]]],
        create: [create('Nueva tarea', 'PRJ_WRITE', `${BASE}/projects/${id(p.id)}/tasks`, [text('title', 'Tarea'), { name: 'dueDate', label: 'Vence', type: 'date', optional: true }, decimal('estimatedHours', 'Horas estimadas', { initial: '0' })])],
        actions: [
            { label: 'Estado', perm: 'PRJ_WRITE', fields: [choose('status', 'Estado', taskStatus)], run: put((r) => `${BASE}/projects/tasks/${id(r.id)}/status`) },
            { label: 'Horas', perm: 'WF_SUBMIT', fields: [day('date', 'Fecha'), decimal('hours', 'Horas'), text('note', 'Nota', { optional: true })], run: post((r) => `${BASE}/projects/tasks/${id(r.id)}/time`) },
        ],
    }],
};

// ---------------- Mantenimiento ----------------
const equipment: Resource = {
    title: 'Equipos', path: () => `${BASE}/maintenance/equipment`,
    columns: [['Código', (r) => r.code], ['Nombre', (r) => r.name], ['Ubicación', (r) => r.location ?? '—']],
    create: [create('Nuevo equipo', 'MNT_WRITE', `${BASE}/maintenance/equipment`, [text('code', 'Código'), text('name', 'Nombre'), text('location', 'Ubicación', { optional: true })])],
    actions: [{ label: 'Plan preventivo', perm: 'MNT_WRITE', fields: [text('title', 'Tarea del plan'), { name: 'everyDays', label: 'Cada cuántos días', type: 'int', initial: '90' }, day('firstDue', 'Primera fecha')], run: post((r) => `${BASE}/maintenance/equipment/${id(r.id)}/plans`) }],
};
const workOrders: Resource = {
    title: 'Órdenes de trabajo', path: () => `${BASE}/maintenance/work-orders`, lookups: { equipment: `${BASE}/maintenance/equipment` },
    columns: [['N.º', (r) => r.number], ['Equipo', (r, lk) => named(lk, 'equipment', r.equipmentId)], ['Descripción', (r) => r.description], ['Fecha', (r) => date(r.dueDate)], ['Estado', (r) => badge(r.status)]],
    create: [
        create('Reportar falla', 'MNT_WRITE', `${BASE}/maintenance/work-orders`, [from('equipmentId', 'Equipo', `${BASE}/maintenance/equipment`, (r) => r.name), text('description', 'Falla', { type: 'textarea' }), day('dueDate', 'Fecha límite')]),
        { label: 'Generar preventivos', perm: 'MNT_WRITE', description: 'Crea las órdenes de los planes que vencen en los próximos 30 días.', run: () => api.postEmpty(`${BASE}/maintenance/work-orders/generate?until=${localDate(30)}`) },
    ],
    actions: [
        { label: 'Cerrar', perm: 'MNT_WRITE', show: (r) => r.status === 'OPEN', fields: [day('date', 'Fecha'), decimal('laborCost', 'Mano de obra', { initial: '0' }), warehouseField({ optional: true }), lines('parts', 'Repuestos (requieren bodega)', [itemField(), decimal('quantity', 'Cantidad')], { optional: true }), text('notes', 'Notas', { optional: true })], run: post((r) => `${BASE}/maintenance/work-orders/${id(r.id)}/complete`) },
        { label: 'Anular', perm: 'MNT_WRITE', destructive: true, show: (r) => r.status === 'OPEN', run: bare((r) => `${BASE}/maintenance/work-orders/${id(r.id)}/cancel`) },
    ],
};

// ---------------- Calidad ----------------
const nonConformities: Resource = {
    title: 'No conformidades', path: () => `${BASE}/quality/nonconformities`, lookups: items,
    columns: [['Producto', (r, lk) => named(lk, 'items', r.itemId)], ['Descripción', (r) => r.description], ['Estado', (r) => badge(r.status)]],
    actions: [{ label: 'Cerrar', perm: 'QA_WRITE', show: (r) => r.status === 'OPEN', description: 'La cierra una persona distinta de quien inspeccionó.', fields: [text('correctiveAction', 'Acción correctiva', { type: 'textarea' }), { name: 'releaseLot', label: 'Liberar el lote bloqueado', type: 'check' }], run: post((r) => `${BASE}/quality/nonconformities/${id(r.id)}/close`) }],
};
const inspections: Resource = {
    title: 'Inspecciones', path: () => `${BASE}/quality/inspections`, lookups: items,
    columns: [['Referencia', (r) => r.reference], ['Producto', (r, lk) => named(lk, 'items', r.itemId)], ['Fecha', (r) => date(r.date)], ['Resultado', (r) => (r.passed ? 'Aprobada' : 'Rechazada')]],
    create: [create('Nueva inspección', 'QA_WRITE', `${BASE}/quality/inspections`, [itemField(), text('lotCode', 'Lote (si falla se bloquea)', { optional: true }), text('reference', 'Referencia'), decimal('quantity', 'Cantidad'), lines('checks', 'Controles', [text('name', 'Control'), { name: 'passed', label: 'Cumple', type: 'check', initial: false }])])],
};

// ---------------- Logística ----------------
const carriers: Resource = {
    title: 'Transportistas', path: () => `${BASE}/logistics/carriers`,
    columns: [['Nombre', (r) => r.name], ['Identificación', (r) => r.identification]],
    create: [create('Nuevo transportista', 'LOG_WRITE', `${BASE}/logistics/carriers`, [text('identification', 'RUC o cédula'), text('name', 'Nombre')])],
};
const shipments: Resource = {
    title: 'Envíos', path: () => `${BASE}/logistics/shipments`, lookups: { carriers: `${BASE}/logistics/carriers` },
    columns: [['N.º', (r) => r.number], ['Destino', (r) => r.destination], ['Transportista', (r, lk) => named(lk, 'carriers', r.carrierId)], ['Fecha', (r) => date(r.plannedDate)], ['Estado', (r) => badge(r.status)]],
    create: [{
        label: 'Planificar envío', perm: 'LOG_WRITE',
        fields: [from('carrierId', 'Transportista', `${BASE}/logistics/carriers`, (r) => r.name),
            lines('deliveries', 'Entregas', [from('id', 'Entrega pendiente', `${BASE}/logistics/deliveries/pending`, (r) => `Pedido ${r.orderNumber} · ${r.customer} · ${r.reference}`)]),
            text('destination', 'Destino'), day('plannedDate', 'Fecha'), text('plate', 'Placa', { optional: true }), text('driver', 'Conductor', { optional: true }), decimal('freightCost', 'Flete', { initial: '0' })],
        run: ({ deliveries, ...v }) => api.post(`${BASE}/logistics/shipments`, { ...v, deliveryIds: (deliveries as Row[]).map((d) => d.id) }),
    }],
    actions: [
        { label: 'Despachar', perm: 'LOG_WRITE', show: (r) => r.status === 'PLANNED', run: (_, r) => api.post(`${BASE}/logistics/shipments/${id(r.id)}/dispatch`, { date: localDate() }) },
        { label: 'Anular', perm: 'LOG_WRITE', destructive: true, show: (r) => r.status === 'PLANNED', run: bare((r) => `${BASE}/logistics/shipments/${id(r.id)}/cancel`) },
        { label: 'Entregado', perm: 'LOG_WRITE', show: (r) => r.status === 'DISPATCHED', fields: [day('date', 'Fecha'), text('receivedBy', 'Quién recibió')], run: post((r) => `${BASE}/logistics/shipments/${id(r.id)}/deliver`) },
        { label: 'No entregado', perm: 'LOG_WRITE', destructive: true, show: (r) => r.status === 'DISPATCHED', fields: [text('reason', 'Motivo')], run: post((r) => `${BASE}/logistics/shipments/${id(r.id)}/fail`) },
    ],
};

// ---------------- SRI ----------------
const vatBoxes: Resource = {
    title: 'Formulario 104 (casilleros para digitar)', perm: 'GL_READ', filters: [yearMonth], path: (f) => `${BASE}/tax/vat-boxes/${ym(f)}`,
    rows: (data) => (data as Row).boxes.map((b: Row) => ({ id: b.box, ...b })),
    columns: [['Casillero', (r) => r.box], ['Concepto', (r) => r.concept], ['Detalle', (r) => r.description], ['Valor', (r) => r.value]],
    create: [{
        label: 'Generar ATS', perm: 'GL_READ', description: 'El XML se valida contra el esquema del SRI; revísalo antes de subirlo.',
        fields: [yearMonth, text('ruc', 'RUC del contribuyente'), text('establishments', 'Establecimientos (001,002)', { initial: '001' })],
        run: async (v) => {
            const f = await api.post<Row>(`${BASE}/tax/ats/${ym(v)}`, { ruc: v.ruc, establishments: String(v.establishments).split(',').map((s) => s.trim()).filter(Boolean) });
            download(f.fileName, f.content);
            return [`${f.fileName}: ${f.purchases} compras, ${f.saleLines} líneas de ventas`, ...f.warnings].join('\n');
        },
    }],
};
const atsFields: FieldDef[] = [
    text('supportCode', 'Código de sustento'), text('documentType', 'Tipo de comprobante', { initial: '01' }), text('authorization', 'Autorización'),
    { name: 'relatedParty', label: 'Parte relacionada', type: 'check' }, text('paymentMethod', 'Forma de pago', { optional: true }),
    decimal('baseNotSubject', 'Base no objeto de IVA', { initial: '0' }), decimal('baseZero', 'Base 0 %', { initial: '0' }), decimal('baseTaxed', 'Base gravada', { initial: '0' }), decimal('baseExempt', 'Base exenta', { initial: '0' }), decimal('ice', 'ICE', { initial: '0' }),
    ...[10, 20, 30, 50, 70, 100].map((p) => decimal(`vatWithheld${p}`, `IVA retenido ${p} %`, { initial: '0' })),
    lines('air', 'Retención en la fuente de renta', [text('code', 'Código de retención'), decimal('base', 'Base'), decimal('percentage', 'Porcentaje'), decimal('amount', 'Valor')], { optional: true }),
    lines('retentions', 'Comprobante de retención emitido (uno)', [text('establishment', 'Establecimiento'), text('emissionPoint', 'Punto de emisión'), text('sequential', 'Secuencial'), text('authorization', 'Autorización de la retención'), { name: 'date', label: 'Fecha', type: 'date' }], { optional: true }),
];
const atsPurchases: Resource = {
    title: 'Datos ATS por compra', perm: 'PUR_READ', filters: [yearMonth], path: () => `${BASE}/purchasing/bills`,
    columns: [['Número', (r) => r.number], ['Fecha', (r) => date(r.billDate)], ['Total', (r) => money(r.total)]],
    actions: [{
        label: 'Completar', perm: 'PUR_WRITE', fields: atsFields,
        run: ({ paymentMethod, retentions, ...v }, r) => api.put(`${BASE}/tax/ats/purchases/${id(r.id)}?billDate=${r.billDate}`,
            { ...v, paymentMethods: paymentMethod ? [paymentMethod] : [], retention: (retentions as Row[])[0] }),
    }],
};

// ---------------- Carga masiva ----------------
const imports: Resource = {
    title: 'Archivos CSV', columns: [],
    create: ([['CUSTOMERS', 'Cargar clientes', 'tipo_id,identificacion,nombre'], ['SUPPLIERS', 'Cargar proveedores', 'ruc,nombre'], ['ITEMS', 'Cargar productos', 'sku,nombre,unidad'], ['OPENING_STOCK', 'Cargar saldos de bodega', 'sku,bodega,cantidad,costo_unitario']] as const)
        .map(([type, label, columns]): Act => ({
            label, description: `Primera fila: ${columns}${type === 'CUSTOMERS' ? ' (tipo_id: 04 RUC, 05 cédula, 06 pasaporte)' : ''}. Reintentar el mismo archivo no duplica registros.`,
            fields: [text('csv', 'CSV', { type: 'textarea' }), ...(type === 'OPENING_STOCK' ? [text('offsetAccount', 'Cuenta de contrapartida (la define tu contador)')] : [])],
            run: async (v) => {
                const r = await api.post<Row>(`${BASE}/intake/bulk/${type}`, { ...v, date: type === 'OPENING_STOCK' ? localDate() : undefined });
                return [`Filas ${r.rows}, cargadas ${r.imported}, ya existían ${r.alreadyExisting}, con error ${r.failed}`, ...r.issues.slice(0, 50).map((i: Row) => `Fila ${i.row}: ${i.message}`)].join('\n');
            },
        })),
};

export const MODULES: ErpModule[] = [
    { id: 'company', title: 'Empresa', anyOf: ['ORG_READ'], resources: [companies] },
    { id: 'approvals', title: 'Aprobaciones ERP', anyOf: ['WF_READ'], resources: [approvals] },
    { id: 'sales', title: 'Ventas y cobros', anyOf: ['AR_READ'], resources: [salesOrders, salesInvoices, customers] },
    { id: 'crm', title: 'CRM', anyOf: ['AR_READ'], resources: [opportunities, pipeline] },
    { id: 'purchasing', title: 'Compras', anyOf: ['PUR_READ'], resources: [requisitions, purchaseOrders, bills, suppliers, replenishment] },
    { id: 'documents', title: 'Documentos SRI', anyOf: ['AR_READ', 'PUR_READ'], resources: [documents] },
    { id: 'inventory', title: 'Inventario', anyOf: ['INV_READ'], resources: [stockItems, lowStock, expiringLots, warehouses] },
    { id: 'production', title: 'Producción', anyOf: ['MFG_READ'], resources: [productionOrders, boms] },
    { id: 'logistics', title: 'Logística', anyOf: ['LOG_READ'], resources: [shipments, carriers] },
    { id: 'maintenance', title: 'Mantenimiento', anyOf: ['MNT_READ'], resources: [workOrders, equipment] },
    { id: 'quality', title: 'Calidad', anyOf: ['QA_READ'], resources: [nonConformities, inspections] },
    { id: 'projects', title: 'Proyectos', anyOf: ['PRJ_READ'], resources: [projects] },
    { id: 'accounting', title: 'Contabilidad', anyOf: ['GL_READ', 'FA_READ', 'BUD_READ', 'BANK_READ'], resources: [income, balance, accounts, banks, assets, budgets] },
    { id: 'taxes', title: 'Impuestos SRI', anyOf: ['GL_READ'], resources: [vatBoxes, atsPurchases] },
    { id: 'imports', title: 'Carga masiva', anyOf: ['AR_WRITE', 'PUR_WRITE', 'INV_WRITE'], resources: [imports] },
];
