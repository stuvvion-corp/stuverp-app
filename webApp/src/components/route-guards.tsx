import { useEffect, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErpContext, type ErpAccess, type LegalEntity } from '@/hooks/use-erp';
import { AccessContext, usePermissions } from '@/hooks/use-permissions';
import { useSession } from '@/hooks/use-session';
import { t } from '@/i18n';
import AppLayout from '@/layouts/app-layout';
import { api, errorMessage } from '@/lib/api';
import type { HrAccess } from '@/lib/hr-types';
import { session } from '@/lib/session';

export function Splash() {
    return <div className="flex min-h-screen items-center justify-center text-sm text-muted-foreground">{t('loading')}</div>;
}

/** Sin sesión → /login. Con sesión carga los permisos de RR. HH. una vez y renderiza el layout. */
export function RequireAuth() {
    const snap = useSession();
    const [access, setAccess] = useState<HrAccess | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [attempt, setAttempt] = useState(0);
    const userId = snap?.status === 'SIGNED_IN' ? snap.userId : null;
    const [erp, setErp] = useState<{ access: ErpAccess | null; entities: LegalEntity[] }>({ access: null, entities: [] });
    const [entityId, setEntityId] = useState('');

    useEffect(() => {
        setErp({ access: null, entities: [] }); setEntityId(''); session.selectLegalEntity(null);
        if (!userId) return;
        let live = true;
        // Sin rol ERP los módulos de gestión simplemente no aparecen.
        api.get<ErpAccess>('/api/v1/erp/access/me')
            .then((access) => { if (live) setErp((s) => ({ ...s, access })); }).catch(() => undefined);
        api.get<LegalEntity[]>('/api/v1/org/entities/selectable')
            .then((entities) => { if (live) setErp((s) => ({ ...s, entities })); }).catch(() => undefined);
        return () => { live = false; };
    }, [userId]);

    useEffect(() => {
        if (!userId) { setAccess(null); return; }
        let live = true;
        setError(null);
        api.get<HrAccess>('/api/v1/hr/me/access')
            .then((a) => { if (live) setAccess(a); })
            .catch((e) => { if (live) setError(errorMessage(e)); });
        return () => { live = false; };
    }, [userId, attempt]);

    if (!snap || snap.status === 'UNKNOWN' || snap.status === 'SIGNING_IN') return <Splash />;
    if (snap.status !== 'SIGNED_IN') return <Navigate to="/login" replace />;
    if (error) {
        return (
            <div className="mx-auto flex min-h-screen max-w-md flex-col justify-center gap-4 p-6">
                <Alert variant="destructive" role="alert">{error}</Alert>
                <Button variant="outline" onClick={() => setAttempt((n) => n + 1)}>Reintentar</Button>
            </div>
        );
    }
    if (!access) return <Splash />;
    const erpValue = {
        can: (p: string) => !!erp.access && (!!erp.access.owner || erp.access.permissions.includes(p)),
        entities: erp.entities, entityId,
        selectEntity: (id: string) => { session.selectLegalEntity(id || null); setEntityId(id); },
    };
    return <AccessContext.Provider value={access}><ErpContext.Provider value={erpValue}><AppLayout /></ErpContext.Provider></AccessContext.Provider>;
}

/** Oculta páginas según permisos (pista de UI; el backend responde 403 igualmente). */
export function Gate({ allow, children }: { allow: (p: ReturnType<typeof usePermissions>) => boolean; children: ReactNode }) {
    const p = usePermissions();
    if (!allow(p)) return <Alert variant="destructive">No tienes permisos para ver esta sección.</Alert>;
    return <>{children}</>;
}
