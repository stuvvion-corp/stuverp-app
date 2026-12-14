package org.stuvvion.stuverp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.stuvvion.stuverp.facade.ApiGatewayCore
import org.stuvvion.stuverp.facade.ApiResponse
import org.stuvvion.stuverp.facade.SessionFacade

/** Pasarela para SwiftUI: callback en el hilo principal; Swift decodifica con Codable. */
class IosApiGateway internal constructor(session: SessionFacade) {
    private val core = ApiGatewayCore(session.container)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun request(method: String, path: String, body: String?, completion: (ApiResponse) -> Unit) {
        scope.launch { completion(core.execute(method, path, body)) }
    }

    fun requestIdempotent(method: String, path: String, body: String?, idempotencyKey: String, completion: (ApiResponse) -> Unit) {
        scope.launch { completion(core.execute(method, path, body, idempotencyKey)) }
    }
}

fun createIosGateway(session: SessionFacade): IosApiGateway = IosApiGateway(session)
