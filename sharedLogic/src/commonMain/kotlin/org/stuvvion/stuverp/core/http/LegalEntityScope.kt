package org.stuvvion.stuverp.core.http

import kotlin.concurrent.Volatile

/** Entidad legal en la que trabaja la persona. null = consolidado (no se envía la cabecera). */
class LegalEntityScope {
    @Volatile var id: String? = null
}
