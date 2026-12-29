package tld.my.simpletv

// The cities to pick for the weather without typing (the picker also searches any place by name), those of the box's country and of
// the launcher's language first; a port of Simple LG launcher's src/data/cities.cpp. And the languages, in the order to choose from.

object Cities {
    private class P(val country: String, val name: Int, val lat: Double, val lon: Double)

    /** a country's largest cities, the capital or the largest first */
    private val PRESETS = listOf(
        P("AZ", R.string.city_baku, 40.4093, 49.8671),
        P("AZ", R.string.city_ganja, 40.6828, 46.3606),
        P("AZ", R.string.city_sumgait, 40.5855, 49.6317),
        P("RU", R.string.city_moscow, 55.7558, 37.6173),
        P("RU", R.string.city_saint_petersburg, 59.9343, 30.3351),
        P("RU", R.string.city_kazan, 55.7961, 49.1064),
        P("RU", R.string.city_yekaterinburg, 56.8389, 60.6057),
        P("RU", R.string.city_novosibirsk, 55.0084, 82.9357),
        P("RU", R.string.city_krasnodar, 45.0355, 38.9753),
        P("RU", R.string.city_sochi, 43.5855, 39.7231),
        P("UA", R.string.city_kyiv, 50.4501, 30.5234),
        P("UA", R.string.city_lviv, 49.8397, 24.0297),
        P("UA", R.string.city_odesa, 46.4825, 30.7233),
        P("BY", R.string.city_minsk, 53.9006, 27.559),
        P("GE", R.string.city_tbilisi, 41.7151, 44.8271),
        P("AM", R.string.city_yerevan, 40.1792, 44.4991),
        P("KZ", R.string.city_astana, 51.1694, 71.4491),
        P("KZ", R.string.city_almaty, 43.2389, 76.8897),
        P("UZ", R.string.city_tashkent, 41.2995, 69.2401),
        P("KG", R.string.city_bishkek, 42.8746, 74.5698),
        P("TR", R.string.city_istanbul, 41.0082, 28.9784),
        P("TR", R.string.city_ankara, 39.9334, 32.8597),
        P("AE", R.string.city_dubai, 25.2048, 55.2708),
        P("DE", R.string.city_berlin, 52.52, 13.405),
        P("DE", R.string.city_munich, 48.1351, 11.582),
        P("DE", R.string.city_hamburg, 53.5511, 9.9937),
        P("FR", R.string.city_paris, 48.8566, 2.3522),
        P("FR", R.string.city_lyon, 45.764, 4.8357),
        P("FR", R.string.city_marseille, 43.2965, 5.3698),
        P("GB", R.string.city_london, 51.5074, -0.1278),
        P("GB", R.string.city_manchester, 53.4808, -2.2426),
        P("ES", R.string.city_madrid, 40.4168, -3.7038),
        P("ES", R.string.city_barcelona, 41.3874, 2.1686),
        P("IT", R.string.city_rome, 41.9028, 12.4964),
        P("IT", R.string.city_milan, 45.4642, 9.19),
        P("PT", R.string.city_lisbon, 38.7223, -9.1393),
        P("PT", R.string.city_porto, 41.1579, -8.6291),
        P("BR", R.string.city_sao_paulo, -23.5505, -46.6333),
        P("BR", R.string.city_rio_de_janeiro, -22.9068, -43.1729),
        P("PL", R.string.city_warsaw, 52.2297, 21.0122),
        P("PL", R.string.city_krakow, 50.0647, 19.945),
        P("CZ", R.string.city_prague, 50.0755, 14.4378),
        P("AT", R.string.city_vienna, 48.2082, 16.3738),
        P("LT", R.string.city_vilnius, 54.6892, 25.2798),
        P("LT", R.string.city_kaunas, 54.9027, 23.9096),
        P("LV", R.string.city_riga, 56.946, 24.1059),
        P("EE", R.string.city_tallinn, 59.437, 24.7535),
        P("SK", R.string.city_bratislava, 48.1482, 17.1067),
        P("HU", R.string.city_budapest, 47.4984, 19.0404),
        P("RO", R.string.city_bucharest, 44.4323, 26.1063),
        P("NL", R.string.city_amsterdam, 52.374, 4.8897),
        P("SI", R.string.city_ljubljana, 46.0511, 14.5051),
        P("HR", R.string.city_zagreb, 45.8144, 15.978),
        P("RS", R.string.city_belgrade, 44.804, 20.4651),
        P("BG", R.string.city_sofia, 42.6975, 23.3242),
        P("GR", R.string.city_athens, 37.9838, 23.7278),
        P("GR", R.string.city_thessaloniki, 40.6436, 22.9309),
        P("SE", R.string.city_stockholm, 59.3294, 18.0687),
        P("DK", R.string.city_copenhagen, 55.6759, 12.5655),
        P("NO", R.string.city_oslo, 59.9127, 10.7461),
        P("FI", R.string.city_helsinki, 60.1695, 24.9354),
        P("VN", R.string.city_hanoi, 21.0245, 105.8412),
        P("VN", R.string.city_ho_chi_minh_city, 10.823, 106.6296),
        P("ID", R.string.city_jakarta, -6.2146, 106.8451),
        P("US", R.string.city_new_york, 40.7128, -74.006),
        P("US", R.string.city_los_angeles, 34.0522, -118.2437),
        P("US", R.string.city_chicago, 41.8781, -87.6298),
        P("CA", R.string.city_toronto, 43.6532, -79.3832),
        P("CA", R.string.city_vancouver, 49.2827, -123.1207),
        P("CN", R.string.city_beijing, 39.9042, 116.4074),
        P("CN", R.string.city_shanghai, 31.2304, 121.4737),
        P("JP", R.string.city_tokyo, 35.6762, 139.6503),
        P("JP", R.string.city_osaka, 34.6937, 135.5023),
        P("KR", R.string.city_seoul, 37.5665, 126.978),
        P("KR", R.string.city_busan, 35.1796, 129.0756),
    )

    /** The countries a launcher language is at home in, the first ones first. */
    private val COUNTRIES = mapOf(
        "en" to listOf("US", "GB", "CA"), "ru" to listOf("RU"), "es" to listOf("ES"), "fr" to listOf("FR"), "de" to listOf("DE", "AT"), "it" to listOf("IT"),
        "pt" to listOf("PT", "BR"), "tr" to listOf("TR"), "uk" to listOf("UA"), "zh" to listOf("CN"), "ja" to listOf("JP"), "ko" to listOf("KR"), "pl" to listOf("PL"),
        "lt" to listOf("LT"), "lv" to listOf("LV"), "et" to listOf("EE"), "cs" to listOf("CZ"), "sk" to listOf("SK"), "sl" to listOf("SI"), "hr" to listOf("HR"), "sr" to listOf("RS"),
        "hu" to listOf("HU"), "ro" to listOf("RO"), "nl" to listOf("NL"), "sv" to listOf("SE"), "da" to listOf("DK"), "no" to listOf("NO"), "fi" to listOf("FI"), "ca" to listOf("ES"),
        "be" to listOf("BY"), "bg" to listOf("BG"), "el" to listOf("GR"), "az" to listOf("AZ"), "vi" to listOf("VN"), "id" to listOf("ID"),
    )

    /** The languages of countries that have several, or one whose own country is another; elsewhere COUNTRIES says it. */
    private val SPOKEN = mapOf(
        "AZ" to listOf("az", "ru"), "BY" to listOf("be", "ru"), "UA" to listOf("uk", "ru"), "KZ" to listOf("ru"), "KG" to listOf("ru"), "UZ" to listOf("ru"), "MD" to listOf("ro", "ru"),
        "LV" to listOf("lv", "ru"), "EE" to listOf("et", "ru"), "FI" to listOf("fi", "sv"), "BE" to listOf("nl", "fr", "de"), "CH" to listOf("de", "fr", "it"), "LU" to listOf("fr", "de"),
        "ES" to listOf("es", "ca"), "AD" to listOf("ca", "es"), "CA" to listOf("en", "fr"), "CY" to listOf("el", "tr"), "ME" to listOf("sr"), "BA" to listOf("hr", "sr"), "IE" to listOf("en"),
        "AU" to listOf("en"), "NZ" to listOf("en"), "ZA" to listOf("en"), "IN" to listOf("en"), "SG" to listOf("en", "zh"), "TW" to listOf("zh"), "HK" to listOf("zh", "en"),
        "MX" to listOf("es"), "AR" to listOf("es"), "CL" to listOf("es"), "CO" to listOf("es"), "PE" to listOf("es"), "UY" to listOf("es"), "EC" to listOf("es"), "VE" to listOf("es"),
    )

    private fun countryName(code: String) = runCatching { java.util.Locale("", code).getDisplayCountry(Lang.current.locale) }.getOrDefault("").ifEmpty { code }

    /** The weather's city until one is chosen. */
    fun first() = City(str(R.string.city_milan), 45.46427, 9.18951, countryName("IT"))

    /** `region`: the box's country ("IT"): its cities first, then those of the launcher language's countries, then the others by the
     *  country's name. */
    fun presets(region: String): List<City> {
        val own = COUNTRIES[Lang.current.code].orEmpty()
        val names = PRESETS.map { it.country }.distinct().associateWith(::countryName)
        fun group(p: P) = if (p.country == region) 0 else own.indexOf(p.country).let { if (it == -1) own.size + 1 else it + 1 }
        val by = java.text.Collator.getInstance(Lang.current.locale)
        return PRESETS.sortedWith { a, b ->
            val ga = group(a); val gb = group(b)
            if (ga != gb) ga - gb else if (ga == own.size + 1) by.compare(names[a.country], names[b.country]) else 0
        }.map { City(str(it.name), it.lat, it.lon, names.getValue(it.country)) }
    }

    /** The languages to choose from: the box's own first (AUTO), its language, those of its country, then the others by their names. */
    fun languages(boxTag: String): List<LangSetting> {
        val lang = boxTag.substringBefore('-').substringBefore('_').lowercase().let { if (it == "nb" || it == "nn") "no" else if (it == "in") "id" else it }
        val country = Regex("[-_]([A-Za-z]{2})\\b").find(boxTag)?.groupValues?.get(1)?.uppercase().orEmpty()
        val all = LangSetting.entries.filter { it != LangSetting.AUTO }
        val near = listOf(lang) + (SPOKEN[country] ?: all.mapNotNull { it.language?.code }.filter { country in COUNTRIES[it].orEmpty() })
        return listOf(LangSetting.AUTO) + (near.mapNotNull { c -> all.firstOrNull { it.language?.code == c } } + all).distinct()
    }
}
