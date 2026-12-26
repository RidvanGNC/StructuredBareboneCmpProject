package org.structured_barebone.data.contract

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headers

/** A server that answers as the contract says and writes down every request that does not fit it. */
class ContractServer(private val contract: BackendContract) {
    val calls = linkedSetOf<String>()
    val problems = mutableListOf<String>()

    suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val call = "${request.method.value} ${request.url.encodedPath}"
        calls += call
        val operation = contract.operation(request.method.value, request.url.encodedPath)
        if (operation == null) {
            problems += "$call is not in the contract"
            return respond("", HttpStatusCode.NotFound)
        }
        problems += operation.problemsWithRequest(request.body.toByteArray().decodeToString()).map { "$call $it" }
        problems += operation.problemsWithHeaders(request.headers.names()).map { "$call $it" }
        val status = operation.successStatus()
        val headers = headers {
            append(HttpHeaders.ContentType, "application/json")
            if (HttpHeaders.ETag in operation.responseHeaders(status)) append(HttpHeaders.ETag, "\"1\"")
        }
        return respond(operation.sampleResponse(status), HttpStatusCode.fromValue(status), headers)
    }
}
