import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { NativeSelect } from '@/components/shared/native-select';
import { PageHeader } from '@/components/shared/page-header';
import { Alert } from '@/components/ui/alert';
import { useErp } from '@/hooks/use-erp';
import { CompanySetup } from './company-setup';
import { ResourceView } from './engine';
import { MODULES } from './modules';

/** Página de un módulo del ERP: muestra solo lo que permiten los permisos efectivos (el backend vuelve a validar). */
export default function ErpModulePage() {
    const { module } = useParams();
    const erp = useErp();
    const [entity, setEntity] = useState(erp.entityId);
    const [created, setCreated] = useState(0);
    const current = MODULES.find((m) => m.id === module);
    if (!current || !current.anyOf.some(erp.can)) return <Alert variant="destructive">No tienes permisos para ver esta sección.</Alert>;
    return (
        <>
            <PageHeader title={current.title} actions={erp.entities.length > 1 ? (
                <NativeSelect value={entity} aria-label="Entidad legal" onChange={(e) => { erp.selectEntity(e.target.value); setEntity(e.target.value); }}>
                    <option value="">Todas las entidades (solo consulta)</option>
                    {erp.entities.map((x) => <option key={x.id} value={x.id}>{x.code} · {x.legalName}</option>)}
                </NativeSelect>
            ) : undefined} />
            {/* key: al cambiar de módulo o entidad se vuelve a cargar todo. */}
            <div className="grid gap-8">
                {current.id === 'company' && erp.can('ORG_WRITE') && <CompanySetup canSeed={erp.can('GL_WRITE')} onDone={() => setCreated((n) => n + 1)} />}
                <div key={`${current.id}-${entity}-${created}`} className="grid gap-8">
                {current.resources.filter((r) => !r.perm || erp.can(r.perm)).map((r) => <ResourceView key={r.title} r={r} can={erp.can} />)}
                </div>
            </div>
        </>
    );
}
