package dev.wiserlocal.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Wiser's cloud Energy service, where the official app keeps the electricity tariff
 * (Settings > Energy management > ElectricityTariff). The tariff is not stored on the hub, so this
 * needs the Wiser account sign-in. Requests carry the account's access token, as the
 * official app's do.
 *
 * GET /tariff answers {"successful":…,"resultCode":…,"resultItem":{tariff}}; POST /tariff
 * takes the tariff itself. Keys are camelCase and enums are strings, as the official app
 * sends them.
 */
class WiserEnergy(
    private val base: String = DEFAULT_BASE,
    private val accessToken: () -> String,
    private val expireToken: () -> Unit,
) {
    /** The saved electricity tariff; one with contract type "None" if nothing has been set up. */
    fun tariff(): ElectricityTariff {
        val text = request("GET", "/tariff", null)
        val json = runCatching { JSONObject(text) }.getOrNull() ?: throw IOException("Wiser's cloud sent a tariff it couldn't read")
        val item = (WiserHub.camelKeys(json) as JSONObject).let { it.optJSONObject("resultItem") ?: it.takeIf { o -> o.has("contractType") } }
        return ElectricityTariff(item ?: ElectricityTariff.empty().json)
    }

    fun saveTariff(tariff: ElectricityTariff) {
        request("POST", "/tariff", tariff.json.toString())
    }

    private fun request(method: String, path: String, body: String?): String {
        repeat(2) { attempt ->
            val conn = URL(base + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 10_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("Authorization", "Bearer ${accessToken()}")
                conn.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = conn.responseCode
                if (code == 401 && attempt == 0) {
                    expireToken() // the access token ran out early; renew it and try once more
                    return@repeat
                }
                if (code == 401 || code == 403) throw CloudAuthException("Wiser's cloud refused the request. Sign in to Wiser again.")
                if (code !in 200..299) throw IOException("Wiser's cloud returned HTTP $code")
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Wiser's cloud refused the sign-in")
    }

    companion object {
        const val DEFAULT_BASE = "https://se-api.wiserhome.com/app/energy/v1.0"
    }
}

/** One price in a tariff: [type] is "Peak", "OffPeak", "Flat" and so on; [rate] is per kWh. */
data class TariffRate(val id: Int, val name: String, val type: String, val rate: Double)

/** When a time-of-use rate applies: days, a start and end time ("HH:mm:ss") and the rate's id. */
data class TariffTimeSlot(val id: Int, val name: String, val days: List<String>, val start: String, val end: String, val rateId: Int)

/**
 * An electricity tariff as the cloud stores it. The JSON is kept whole, so saving from this
 * app never drops fields it doesn't edit (a dynamic price provider, say).
 */
class ElectricityTariff(val json: JSONObject) {
    /** "None" (no contract), "FlatRate", "TimeOfUse" or "Dynamic". */
    val contractType: String get() = json.optString("contractType", "None").ifEmpty { "None" }
    /** The supply limit in [limitType] units; W is stored in watts and shown as kW. */
    val limit: Double get() = json.optDouble("limit", 0.0).takeUnless { it.isNaN() } ?: 0.0
    /** "kVA", "A", "W" or "Undefined". */
    val limitType: String get() = json.optString("limitType", "kVA").ifEmpty { "kVA" }
    /** The standing charge and how often it is paid: "Daily", "Weekly", "Monthly" or "Yearly". */
    val subscription: Double get() = json.optDouble("subscription", 0.0).takeUnless { it.isNaN() } ?: 0.0
    val subscriptionType: String get() = json.optString("subscriptionType", "Daily").ifEmpty { "Daily" }
    /** ISO code, e.g. "GBP". */
    val currency: String get() = json.optString("currency", "").ifEmpty { "GBP" }
    val dynamicAvailable: Boolean get() = (json.optJSONObject("dynamicPricesProviders")?.length() ?: 0) > 0

    val rates: List<TariffRate> get() = json.optJSONArray("rates").objects().map {
        TariffRate(it.optInt("id"), it.optString("rateName"), it.optString("rateType"), it.optDouble("rate", 0.0))
    }

    val slots: List<TariffTimeSlot> get() = json.optJSONArray("schedules").objects().map { o ->
        TariffTimeSlot(
            o.optInt("id"), o.optString("name"),
            DAYS.filter { o.optBoolean(it.lowercase()) },
            o.optString("startTime"), o.optString("endTime"), o.optInt("rateId"),
        )
    }

    /** A copy with [change] applied to its JSON. */
    fun edit(change: JSONObject.() -> Unit): ElectricityTariff = ElectricityTariff(JSONObject(json.toString()).apply(change))

    /**
     * Switches contract type the way the official app does: no contract clears the rates and
     * time slots; a flat rate keeps a single "Peak" rate; time of use starts from a "Peak" rate.
     */
    fun withContract(type: String): ElectricityTariff = edit {
        put("contractType", type)
        val current = this@ElectricityTariff
        when (type) {
            "None", "Dynamic" -> { put("rates", JSONArray()); put("schedules", JSONArray()) }
            "FlatRate" -> {
                val keep = current.rates.singleOrNull()?.takeIf { it.type == "Peak" }
                put("rates", JSONArray().put(rateJson(keep?.id ?: 0, keep?.name ?: "Flat rate", "Peak", keep?.rate ?: 0.0)))
                put("schedules", JSONArray())
            }
            "TimeOfUse" -> if (current.rates.none { it.type == "Peak" }) {
                put("rates", JSONArray().put(rateJson(0, "Peak", "Peak", 0.0)))
                put("schedules", JSONArray())
            }
        }
    }

    fun withRates(rates: List<TariffRate>): ElectricityTariff = edit {
        put("rates", JSONArray(rates.map { rateJson(it.id, it.name, it.type, it.rate) }))
        put("rateIndex", (rates.maxOfOrNull { it.id } ?: -1) + 1)
    }

    fun withSlots(slots: List<TariffTimeSlot>): ElectricityTariff = edit {
        put("schedules", JSONArray(slots.map { s ->
            JSONObject().put("id", s.id).put("name", s.name)
                .put("startTime", s.start).put("endTime", s.end).put("rateId", s.rateId)
                .apply { DAYS.forEach { d -> put(d.lowercase(), d in s.days) } }
        }))
        put("scheduleIndex", (slots.maxOfOrNull { it.id } ?: -1) + 1)
    }

    companion object {
        val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

        /** What the official app starts from when nothing is saved yet. */
        fun empty() = ElectricityTariff(
            JSONObject().put("id", 0).put("contractType", "None").put("limit", 0).put("limitType", "kVA")
                .put("subscriptionType", "Daily").put("subscription", 0).put("currency", "GBP")
                .put("rateIndex", 0).put("scheduleIndex", 0).put("rates", JSONArray()).put("schedules", JSONArray()),
        )

        private fun rateJson(id: Int, name: String, type: String, rate: Double) =
            JSONObject().put("id", id).put("rateName", name).put("rateType", type).put("rate", rate)

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}
