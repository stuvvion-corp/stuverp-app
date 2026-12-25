import { createContext, useContext } from 'react';

export type ErpAccess = { owner?: boolean; permissions: string[] };
export type LegalEntity = { id: string; code: string; legalName: string };
export type Erp = { can: (permission: string) => boolean; entities: LegalEntity[]; entityId: string; selectEntity: (id: string) => void };

/** Acceso ERP (`GET /api/v1/erp/access/me`) y entidades legales, cargados una vez por sesión en RequireAuth. */
export const ErpContext = createContext<Erp>({ can: () => false, entities: [], entityId: '', selectEntity: () => undefined });
export const useErp = () => useContext(ErpContext);
