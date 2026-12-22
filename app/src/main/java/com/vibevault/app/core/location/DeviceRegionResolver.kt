package com.vibevault.app.core.location

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.TimeZone

/**
 * Zero-permission device region resolved from carrier / SIM ISO, device locale and time zone.
 */
data class DeviceRegion(
    val countryCode: String,
    val countryName: String,
    val cityName: String? = null
) {
    /** Short pill label, e.g. "AL • Tirana" or "US • United States". */
    val pillLabel: String
        get() = countryCode + " • " + (cityName ?: countryName)

    /** "Top Hits in Tirana" when a city is known, otherwise "Top Hits in Albania". */
    val topHitsTitle: String
        get() = "Top Hits in " + (cityName ?: countryName)

    val localSearchQuery: String
        get() = "Top music hits " + countryName
}

/**
 * Resolves the user's country and city WITHOUT any location, phone-state or network permission.
 * Priority: TelephonyManager.networkCountryIso -> simCountryIso -> Locale.getDefault().country ->
 * TimeZone.getDefault().id mapping -> "US". The city comes from the device time zone
 * (e.g. "Europe/Tirane" -> "Tirana") when that time zone belongs to the resolved country.
 */
object DeviceRegionResolver {

    fun resolve(context: Context): DeviceRegion {
        val telephony = runCatching {
            context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()
        val networkIso = runCatching { telephony?.networkCountryIso }.getOrNull()
        val simIso = runCatching { telephony?.simCountryIso }.getOrNull()
        val localeCountry = runCatching { Locale.getDefault().country }.getOrNull()
        val timeZoneId = runCatching { TimeZone.getDefault().id }.getOrNull()
        return resolveFromSignals(networkIso, simIso, localeCountry, timeZoneId)
    }

    /** Pure, deterministic resolution used by [resolve] and by unit tests. */
    fun resolveFromSignals(
        networkCountryIso: String?,
        simCountryIso: String?,
        localeCountry: String?,
        timeZoneId: String?
    ): DeviceRegion {
        val tzEntry = timeZoneId?.trim()?.let { TIMEZONE_REGIONS[it] }
        val iso = listOf(networkCountryIso, simCountryIso, localeCountry)
            .mapNotNull { normalizeIso(it) }
            .firstOrNull()
            ?: tzEntry?.first
            ?: zoneCountry(timeZoneId)
            ?: DEFAULT_COUNTRY

        val city = when {
            tzEntry != null && tzEntry.first == iso -> tzEntry.second
            tzEntry == null && zoneCountry(timeZoneId).let { it == null || it == iso } -> cityFromZoneId(timeZoneId, iso)
            else -> null
        }
        return DeviceRegion(
            countryCode = iso,
            countryName = countryNameFor(iso, tzEntry),
            cityName = city
        )
    }

    fun normalizeIso(raw: String?): String? {
        val v = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (v.length != 2 || !v.all { it in 'A'..'Z' }) return null
        if (v == "ZZ") return null
        return if (v == "UK") "GB" else v
    }

    private fun countryNameFor(iso: String, tzEntry: Triple<String, String?, String>?): String {
        if (tzEntry != null && tzEntry.first == iso) return tzEntry.third
        COUNTRY_NAMES[iso]?.let { return it }
        val name = runCatching { Locale.Builder().setRegion(iso).build().getDisplayCountry(Locale.ENGLISH) }.getOrNull()
        return if (name.isNullOrBlank() || name == iso) iso else name
    }

    private fun cityFromZoneId(timeZoneId: String?, iso: String): String? {
        val id = timeZoneId?.trim().orEmpty()
        if (!id.contains('/')) return null
        val city = id.substringAfterLast('/').replace('_', ' ').trim()
        return city.takeIf { it.isNotEmpty() && iso.isNotEmpty() }
    }

    const val DEFAULT_COUNTRY = "US"

    private val COUNTRY_NAMES: Map<String, String> = mapOf(
        "AL" to "Albania", "US" to "United States", "GB" to "United Kingdom", "XK" to "Kosovo",
        "IT" to "Italy", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "GR" to "Greece",
        "TR" to "Turkey", "MK" to "North Macedonia", "ME" to "Montenegro", "RS" to "Serbia",
        "BA" to "Bosnia and Herzegovina", "HR" to "Croatia", "CH" to "Switzerland", "AT" to "Austria",
        "NL" to "Netherlands", "BE" to "Belgium", "SE" to "Sweden", "NO" to "Norway", "DK" to "Denmark",
        "FI" to "Finland", "PL" to "Poland", "PT" to "Portugal", "IE" to "Ireland", "CA" to "Canada",
        "MX" to "Mexico", "BR" to "Brazil", "AR" to "Argentina", "AU" to "Australia", "NZ" to "New Zealand",
        "JP" to "Japan", "KR" to "South Korea", "IN" to "India", "AE" to "United Arab Emirates",
        "SA" to "Saudi Arabia", "EG" to "Egypt", "ZA" to "South Africa", "NG" to "Nigeria"
    )

    /** Time zone ID -> (ISO country, city display name, country display name). */
    internal val TIMEZONE_REGIONS: Map<String, Triple<String, String?, String>> = mapOf(
        "Europe/Tirane" to Triple("AL", "Tirana", "Albania"),
        "America/New_York" to Triple("US", "New York", "United States"),
        "America/Detroit" to Triple("US", "Detroit", "United States"),
        "America/Chicago" to Triple("US", "Chicago", "United States"),
        "America/Denver" to Triple("US", "Denver", "United States"),
        "America/Phoenix" to Triple("US", "Phoenix", "United States"),
        "America/Los_Angeles" to Triple("US", "Los Angeles", "United States"),
        "America/Anchorage" to Triple("US", "Anchorage", "United States"),
        "Pacific/Honolulu" to Triple("US", "Honolulu", "United States"),
        "America/Toronto" to Triple("CA", "Toronto", "Canada"),
        "America/Vancouver" to Triple("CA", "Vancouver", "Canada"),
        "America/Montreal" to Triple("CA", "Montreal", "Canada"),
        "America/Mexico_City" to Triple("MX", "Mexico City", "Mexico"),
        "America/Sao_Paulo" to Triple("BR", "São Paulo", "Brazil"),
        "America/Argentina/Buenos_Aires" to Triple("AR", "Buenos Aires", "Argentina"),
        "America/Buenos_Aires" to Triple("AR", "Buenos Aires", "Argentina"),
        "Europe/London" to Triple("GB", "London", "United Kingdom"),
        "Europe/Rome" to Triple("IT", "Rome", "Italy"),
        "Europe/Berlin" to Triple("DE", "Berlin", "Germany"),
        "Europe/Paris" to Triple("FR", "Paris", "France"),
        "Europe/Madrid" to Triple("ES", "Madrid", "Spain"),
        "Europe/Athens" to Triple("GR", "Athens", "Greece"),
        "Europe/Istanbul" to Triple("TR", "Istanbul", "Turkey"),
        "Europe/Skopje" to Triple("MK", "Skopje", "North Macedonia"),
        "Europe/Podgorica" to Triple("ME", "Podgorica", "Montenegro"),
        "Europe/Belgrade" to Triple("RS", "Belgrade", "Serbia"),
        "Europe/Sarajevo" to Triple("BA", "Sarajevo", "Bosnia and Herzegovina"),
        "Europe/Zagreb" to Triple("HR", "Zagreb", "Croatia"),
        "Europe/Zurich" to Triple("CH", "Zurich", "Switzerland"),
        "Europe/Vienna" to Triple("AT", "Vienna", "Austria"),
        "Europe/Amsterdam" to Triple("NL", "Amsterdam", "Netherlands"),
        "Europe/Brussels" to Triple("BE", "Brussels", "Belgium"),
        "Europe/Stockholm" to Triple("SE", "Stockholm", "Sweden"),
        "Europe/Oslo" to Triple("NO", "Oslo", "Norway"),
        "Europe/Copenhagen" to Triple("DK", "Copenhagen", "Denmark"),
        "Europe/Helsinki" to Triple("FI", "Helsinki", "Finland"),
        "Europe/Warsaw" to Triple("PL", "Warsaw", "Poland"),
        "Europe/Lisbon" to Triple("PT", "Lisbon", "Portugal"),
        "Europe/Dublin" to Triple("IE", "Dublin", "Ireland"),
        "Europe/Pristina" to Triple("XK", "Pristina", "Kosovo"),
        "Australia/Sydney" to Triple("AU", "Sydney", "Australia"),
        "Australia/Melbourne" to Triple("AU", "Melbourne", "Australia"),
        "Pacific/Auckland" to Triple("NZ", "Auckland", "New Zealand"),
        "Asia/Tokyo" to Triple("JP", "Tokyo", "Japan"),
        "Asia/Seoul" to Triple("KR", "Seoul", "South Korea"),
        "Asia/Kolkata" to Triple("IN", "Kolkata", "India"),
        "Asia/Calcutta" to Triple("IN", "Kolkata", "India"),
        "Asia/Dubai" to Triple("AE", "Dubai", "United Arab Emirates"),
        "Asia/Riyadh" to Triple("SA", "Riyadh", "Saudi Arabia"),
        "Africa/Cairo" to Triple("EG", "Cairo", "Egypt"),
        "Africa/Johannesburg" to Triple("ZA", "Johannesburg", "South Africa"),
        "Africa/Lagos" to Triple("NG", "Lagos", "Nigeria"), "Europe/Ljubljana" to Triple("SI", "Ljubljana", "Slovenia")
    )

    /** Best-effort zone -> ISO lookup: explicit table first, then the platform ICU time-zone database. */
    internal fun zoneCountry(timeZoneId: String?): String? {
        val id = timeZoneId?.trim().orEmpty()
        if (id.isEmpty()) return null
        TIMEZONE_REGIONS[id]?.let { return it.first }
        return runCatching {
            android.icu.util.TimeZone.getRegion(id)?.let { normalizeIso(it) }?.takeIf { it != "001" }
        }.getOrNull()
    }
}
