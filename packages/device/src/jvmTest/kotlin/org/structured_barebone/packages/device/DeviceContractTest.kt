package org.structured_barebone.packages.device

import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.runBlocking
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.contract.BackendContract
import org.structured_barebone.data.contract.ContractServer
import org.structured_barebone.packages.device.data.Device
import org.structured_barebone.packages.device.data.DeviceCredentials
import org.structured_barebone.packages.device.data.DevicePaths
import org.structured_barebone.packages.device.data.DeviceRepository
import org.structured_barebone.packages.device.data.DeviceSessionMethod
import org.structured_barebone.packages.device.data.DeviceTokenResponse
import org.structured_barebone.packages.device.data.PairingCode
import org.structured_barebone.shared.model.Result
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every call of the package against the copy of the contract of a backend with `--auth devices`, like `BackendContractTest` in `:data`. */
class DeviceContractTest {
    private val text = File("../../contracts/backend/v1.devices.json").readText()

    /** Calls everything the package uses. */
    private fun run(contract: BackendContract): ContractServer = runBlocking {
        val server = ContractServer(contract)
        val engine = MockEngine { request -> with(server) { answer(request) } }
        val config = AppConfig("https://api.test")
        val client = createHttpClient(engine, HttpClientOptions(maxRetries = 0))
        val method = DeviceSessionMethod(config)
        val tokens = InMemoryTokenProvider()
        val devices = DeviceRepository(client, config, tokens, emptySet())
        val answers = mapOf(
            "register" to devices.register("Phone", "code"),
            "devices" to devices.devices(),
            "pairing code" to devices.createPairingCode(),
            "remove" to devices.remove(ID),
        )
        for ((name, answer) in answers) if (answer is Result.Error) server.problems += "the answer to '$name' is not readable"
        // The contract gives every text its own field name, so this is the token the server has sent.
        val secret = DeviceCredentials(ID, "group", "key").toSecret()
        if (runCatching { method.refresh(client, secret).accessToken }.getOrNull() != "accessToken") server.problems += "the answer to 'token' is not readable"
        method.revoke(client, secret)
        server
    }

    private fun responseProblems(contract: BackendContract): List<String> = listOf(
        contract.operation("POST", PREFIX + DevicePaths.REGISTER) to DeviceCredentials.serializer(),
        contract.operation("POST", PREFIX + DevicePaths.TOKEN) to DeviceTokenResponse.serializer(),
        contract.operation("GET", PREFIX + DevicePaths.DEVICES) to Device.serializer(),
        contract.operation("POST", PREFIX + DevicePaths.PAIRING_CODES) to PairingCode.serializer(),
    ).flatMap { (operation, type) -> operation!!.problemsWithResponse(200, type.descriptor) }

    @Test
    fun every_request_is_in_the_contract() = assertEquals(emptyList(), run(BackendContract(text)).problems)

    @Test
    fun every_field_that_is_read_is_in_the_contract() = assertEquals(emptyList(), responseProblems(BackendContract(text)))

    @Test
    fun every_address_is_exercised_here() {
        val known = DevicePaths::class.java.declaredFields.filter { it.type == String::class.java }.map { PREFIX + it.get(null) }

        val called = run(BackendContract(text)).calls.map { it.substringAfter(' ').substringBefore("/$ID") }

        assertEquals(known.toSet(), called.toSet())
    }

    @Test
    fun a_renamed_field_is_noticed() {
        for (field in listOf("name", "pairingCode", "deviceId", "key", "accessToken", "isCurrent", "code")) {
            assertTrue(run(BackendContract(text.replace("\"$field\"", "\"renamed\""))).problems.isNotEmpty(), field)
        }
        for (field in listOf("groupId", "registeredAt", "lastSeenAt", "expiresAt")) {
            val problems = responseProblems(BackendContract(text.replace("\"$field\"", "\"renamed\"")))
            assertTrue(problems.any { "'$field'" in it }, "$field: $problems")
        }
    }

    private companion object {
        const val PREFIX = "/api/v1"
        const val ID = "0197a3c4-5b6d-7e8f-9a0b-1c2d3e4f5a6b"
    }
}
