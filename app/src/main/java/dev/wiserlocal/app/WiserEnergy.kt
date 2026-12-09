package dev.wiserlocal.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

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
    /** Debug builds only: receives each energy reply as (path, body), to check the parsing against. */
    private val debugDump: ((String, String) -> Unit)? = null,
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

    /**
     * Energy used per device over [range], from the period starting at [date]: hours of a day,
     * days of a month, months of a year, or every year. GET /historic/loads/{range}/{yyyy-MM-dd}.
     */
    fun loadHistory(range: EnergyRange, date: LocalDate): LoadHistory {
        val start = range.periodStart(date)?.toString() ?: ""
        val o = json(request("GET", "/historic/loads/${range.path}/$start", null))
        fun loads(key: String) = o.optJSONArray(key).objects().map {
            EnergyLoad(it.optString("type"), it.optString("deviceUuid").ifEmpty { null }, it.optString("deviceName").ifEmpty { it.optString("type") })
        }
        fun periods(key: String) = o.optJSONArray(key).objects().mapNotNull { p ->
            val time = parseTime(p.optString("periodStart")) ?: return@mapNotNull null
            val kwh = p.optJSONArray("loadsKwh").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optDouble(it, 0.0).orZero() } }
            // Without a whole-home meter the cloud's totals are 0, so never show less than the devices measured.
            LoadPeriod(time, kwh, maxOf(p.optNullDouble("totalConsumptionKwh") ?: 0.0, kwh.sum()))
        }
        val measured = periods("loadData")
        val estimated = measured.isEmpty() && o.optJSONArray("estimatedLoadData")?.length() ?: 0 > 0
        return LoadHistory(
            range = range,
            date = date,
            loads = if (estimated) loads("estimatedLoads") else loads("loads"),
            periods = (if (estimated) periods("estimatedLoadData") else measured).sortedBy { it.start },
            totalKwh = o.optNullDouble("totalConsumptionKwh"),
            estimated = estimated,
        )
    }

    /** What is drawing power now, and today's use so far. GET /live; the official app polls it every few seconds. */
    fun live(): LiveEnergy {
        val o = json(request("GET", "/live", null))
        return LiveEnergy(
            totalKw = o.optNullDouble("totalKw"),
            gridKw = o.optNullDouble("gridKw"),
            todayKwh = o.optNullDouble("totalConsumptionKwh"),
            loads = o.optJSONArray("loads").objects().map {
                LiveLoad(it.optString("type"), it.optString("deviceName").ifEmpty { it.optString("type") }, it.optDouble("loadKw", 0.0).orZero())
            },
            hourly = o.optJSONArray("hourlyConsumption").objects().mapNotNull { h ->
                val time = parseTime(h.optString("periodStart")) ?: return@mapNotNull null
                time to listOfNotNull(h.optNullDouble("gridKwh"), h.optNullDouble("solarKwh"), h.optNullDouble("batteryKwh")).sum()
            }.sortedBy { it.first },
        )
    }

    /** Parses a reply, with keys made camelCase whichever way the server cased them. */
    private fun json(text: String): JSONObject {
        val raw = runCatching { JSONObject(text) }.getOrNull() ?: throw IOException("Wiser's cloud sent energy data it couldn't read")
        val o = WiserHub.camelKeys(raw) as JSONObject
        return o.optJSONObject("resultItem") ?: o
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
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                if (method == "GET") debugDump?.let { dump -> runCatching { dump(path, text) } }
                return text
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Wiser's cloud refused the sign-in")
    }

    companion object {
        const val DEFAULT_BASE = "https://se-api.wiserhome.com/app/energy/v1.0"

        /** Times come as UTC ("…Z" or with an offset) or plain; shown in the phone's time zone. */
        fun parseTime(text: String): LocalDateTime? = when {
            text.isEmpty() -> null
            else -> runCatching { OffsetDateTime.parse(text).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }
                .recoverCatching { LocalDateTime.parse(text) }
                .recoverCatching { LocalDate.parse(text.take(10)).atStartOfDay() }
                .getOrNull()
        }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

        private fun JSONObject.optNullDouble(key: String): Double? =
            if (isNull(key)) null else optDouble(key).takeUnless { it.isNaN() }

        private fun Double.orZero() = if (isNaN()) 0.0 else this
    }
}

/** History views as the official app names them: Hours (a day), Days (a month), Months (a year), Years (all time). */
enum class EnergyRange(val path: String, val label: String) {
    DAY("day", "Hours"), MONTH("month", "Days"), YEAR("year", "Months"), ALL("alltime", "Years");

    /** The first day of the period containing [date]; null for all time. */
    fun periodStart(date: LocalDate): LocalDate? = when (this) {
        DAY -> date
        MONTH -> date.withDayOfMonth(1)
        YEAR -> date.withDayOfYear(1)
        ALL -> null
    }

    /** The same kind of period, [steps] before or after. */
    fun step(date: LocalDate, steps: Long): LocalDate = when (this) {
        DAY -> date.plusDays(steps)
        MONTH -> date.withDayOfMonth(1).plusMonths(steps)
        YEAR -> date.withDayOfYear(1).plusYears(steps)
        ALL -> date
    }
}

/** A device or group that energy is counted for, e.g. a smart plug. */
data class EnergyLoad(val type: String, val uuid: String?, val name: String)

/** One bar of history: when it starts and the kWh for each load, in the same order as [LoadHistory.loads]. */
data class LoadPeriod(val start: LocalDateTime, val kwh: List<Double>, val total: Double)

data class LoadHistory(
    val range: EnergyRange,
    val date: LocalDate,
    val loads: List<EnergyLoad>,
    val periods: List<LoadPeriod>,
    val totalKwh: Double?,
    /** True when only Wiser's estimates are available, not measurements. */
    val estimated: Boolean,
) {
    /** The cloud's total, but never less than the devices measured (it is 0 without a whole-home meter). */
    val total: Double get() = maxOf(totalKwh ?: 0.0, periods.sumOf { it.total })

    /** Each load's kWh over the whole period. */
    fun loadTotals(): List<Double> = loads.indices.map { i -> periods.sumOf { it.kwh.getOrElse(i) { 0.0 } } }
}

data class LiveLoad(val type: String, val name: String, val kw: Double)

data class LiveEnergy(
    val totalKw: Double?,
    val gridKw: Double?,
    val todayKwh: Double?,
    val loads: List<LiveLoad>,
    /** Today's use per hour, kWh. */
    val hourly: List<Pair<LocalDateTime, Double>>,
) {
    /**
     * No whole-home meter: the cloud then reports 0 for the home's power and today's use, and
     * its hourly figures are grid readings that are all missing. Only the devices are measured.
     */
    val noMeter: Boolean get() = gridKw == null

    /** Power being used now: the cloud's figure, but never less than the devices add up to. */
    val nowKw: Double get() = maxOf(totalKw ?: 0.0, loads.sumOf { it.kw })

    /** With no meter, today's use and hourly figures taken from the devices' own history instead. */
    fun withToday(today: LoadHistory): LiveEnergy =
        copy(todayKwh = today.total, hourly = today.periods.map { it.start to it.total })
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
