package com.joselegend.udl

import com.badlogic.gdx.graphics.Color

data class CountryInfo(
    val name: String,
    val code: String,
    val confederation: String
)

object CountryDb {
    private const val RAW = """
Afghanistan|AFG|AFC
Australia|AUS|AFC
Bahrain|BHR|AFC
Bangladesh|BAN|AFC
Bhutan|BHU|AFC
Brunei|BRU|AFC
Cambodia|CAM|AFC
China|CHN|AFC
Chinese Taipei|TPE|AFC
Guam|GUM|AFC
Hong Kong|HKG|AFC
India|IND|AFC
Indonesia|IDN|AFC
Iran|IRN|AFC
Iraq|IRQ|AFC
Japan|JPN|AFC
Jordan|JOR|AFC
Kuwait|KUW|AFC
Kyrgyzstan|KGZ|AFC
Laos|LAO|AFC
Lebanon|LBN|AFC
Macau|MAC|AFC
Malaysia|MAS|AFC
Maldives|MDV|AFC
Mongolia|MNG|AFC
Myanmar|MYA|AFC
Nepal|NEP|AFC
North Korea|PRK|AFC
Oman|OMA|AFC
Pakistan|PAK|AFC
Palestine|PLE|AFC
Philippines|PHI|AFC
Qatar|QAT|AFC
Saudi Arabia|KSA|AFC
Singapore|SIN|AFC
South Korea|KOR|AFC
Sri Lanka|SRI|AFC
Syria|SYR|AFC
Tajikistan|TJK|AFC
Thailand|THA|AFC
Timor-Leste|TLS|AFC
Turkmenistan|TKM|AFC
United Arab Emirates|UAE|AFC
Uzbekistan|UZB|AFC
Vietnam|VIE|AFC
Yemen|YEM|AFC
Algeria|ALG|CAF
Angola|ANG|CAF
Benin|BEN|CAF
Botswana|BOT|CAF
Burkina Faso|BFA|CAF
Burundi|BDI|CAF
Cameroon|CMR|CAF
Cape Verde|CPV|CAF
Central African Republic|CTA|CAF
Chad|CHA|CAF
Comoros|COM|CAF
Congo|CGO|CAF
DR Congo|COD|CAF
Djibouti|DJI|CAF
Egypt|EGY|CAF
Equatorial Guinea|EQG|CAF
Eritrea|ERI|CAF
Eswatini|SWZ|CAF
Ethiopia|ETH|CAF
Gabon|GAB|CAF
Gambia|GAM|CAF
Ghana|GHA|CAF
Guinea|GUI|CAF
Guinea-Bissau|GNB|CAF
Ivory Coast|CIV|CAF
Kenya|KEN|CAF
Lesotho|LES|CAF
Liberia|LBR|CAF
Libya|LBY|CAF
Madagascar|MAD|CAF
Malawi|MWI|CAF
Mali|MLI|CAF
Mauritania|MTN|CAF
Mauritius|MRI|CAF
Morocco|MAR|CAF
Mozambique|MOZ|CAF
Namibia|NAM|CAF
Niger|NIG|CAF
Nigeria|NGA|CAF
Rwanda|RWA|CAF
São Tomé and Príncipe|STP|CAF
Senegal|SEN|CAF
Seychelles|SEY|CAF
Sierra Leone|SLE|CAF
Somalia|SOM|CAF
South Africa|RSA|CAF
South Sudan|SSD|CAF
Sudan|SDN|CAF
Tanzania|TAN|CAF
Togo|TOG|CAF
Tunisia|TUN|CAF
Uganda|UGA|CAF
Zambia|ZAM|CAF
Zimbabwe|ZIM|CAF
Anguilla|AIA|CONCACAF
Antigua and Barbuda|ATG|CONCACAF
Aruba|ARU|CONCACAF
Bahamas|BAH|CONCACAF
Barbados|BRB|CONCACAF
Belize|BLZ|CONCACAF
Bermuda|BER|CONCACAF
British Virgin Islands|VGB|CONCACAF
Canada|CAN|CONCACAF
Cayman Islands|CAY|CONCACAF
Costa Rica|CRC|CONCACAF
Cuba|CUB|CONCACAF
Curaçao|CUW|CONCACAF
Dominica|DMA|CONCACAF
Dominican Republic|DOM|CONCACAF
El Salvador|SLV|CONCACAF
Grenada|GRN|CONCACAF
Guatemala|GUA|CONCACAF
Guyana|GUY|CONCACAF
Haiti|HAI|CONCACAF
Honduras|HON|CONCACAF
Jamaica|JAM|CONCACAF
Mexico|MEX|CONCACAF
Montserrat|MSR|CONCACAF
Nicaragua|NCA|CONCACAF
Panama|PAN|CONCACAF
Puerto Rico|PUR|CONCACAF
Saint Kitts and Nevis|SKN|CONCACAF
Saint Lucia|LCA|CONCACAF
Saint Vincent and the Grenadines|VIN|CONCACAF
Suriname|SUR|CONCACAF
Trinidad and Tobago|TRI|CONCACAF
Turks and Caicos Islands|TCA|CONCACAF
United States|USA|CONCACAF
US Virgin Islands|VIR|CONCACAF
Argentina|ARG|CONMEBOL
Bolivia|BOL|CONMEBOL
Brazil|BRA|CONMEBOL
Chile|CHI|CONMEBOL
Colombia|COL|CONMEBOL
Ecuador|ECU|CONMEBOL
Paraguay|PAR|CONMEBOL
Peru|PER|CONMEBOL
Uruguay|URU|CONMEBOL
Venezuela|VEN|CONMEBOL
American Samoa|ASA|OFC
Cook Islands|COK|OFC
Fiji|FIJ|OFC
New Caledonia|NCL|OFC
New Zealand|NZL|OFC
Papua New Guinea|PNG|OFC
Samoa|SAM|OFC
Solomon Islands|SOL|OFC
Tahiti|TAH|OFC
Tonga|TGA|OFC
Vanuatu|VAN|OFC
Albania|ALB|UEFA
Andorra|AND|UEFA
Armenia|ARM|UEFA
Austria|AUT|UEFA
Azerbaijan|AZE|UEFA
Belarus|BLR|UEFA
Belgium|BEL|UEFA
Bosnia and Herzegovina|BIH|UEFA
Bulgaria|BUL|UEFA
Croatia|CRO|UEFA
Cyprus|CYP|UEFA
Czech Republic|CZE|UEFA
Denmark|DEN|UEFA
England|ENG|UEFA
Estonia|EST|UEFA
Faroe Islands|FRO|UEFA
Finland|FIN|UEFA
France|FRA|UEFA
Georgia|GEO|UEFA
Germany|GER|UEFA
Gibraltar|GIB|UEFA
Greece|GRE|UEFA
Hungary|HUN|UEFA
Iceland|ISL|UEFA
Israel|ISR|UEFA
Italy|ITA|UEFA
Kazakhstan|KAZ|UEFA
Kosovo|KVX|UEFA
Latvia|LVA|UEFA
Liechtenstein|LIE|UEFA
Lithuania|LTU|UEFA
Luxembourg|LUX|UEFA
Malta|MLT|UEFA
Moldova|MDA|UEFA
Montenegro|MNE|UEFA
Netherlands|NED|UEFA
North Macedonia|MKD|UEFA
Northern Ireland|NIR|UEFA
Norway|NOR|UEFA
Poland|POL|UEFA
Portugal|POR|UEFA
Republic of Ireland|IRL|UEFA
Romania|ROU|UEFA
Russia|RUS|UEFA
San Marino|SMR|UEFA
Scotland|SCO|UEFA
Serbia|SRB|UEFA
Slovakia|SVK|UEFA
Slovenia|SVN|UEFA
Spain|ESP|UEFA
Sweden|SWE|UEFA
Switzerland|SUI|UEFA
Turkey|TUR|UEFA
Ukraine|UKR|UEFA
Wales|WAL|UEFA
""".trimIndent()

    private val COLORS: Map<String, Pair<String, String>> = mapOf(
        "BRA" to ("#009C3B" to "#FFDF00"),
        "ARG" to ("#74ACDF" to "#FFFFFF"),
        "FRA" to ("#0055A4" to "#FFFFFF"),
        "ENG" to ("#FFFFFF" to "#CE1124"),
        "ESP" to ("#AA151B" to "#F1BF00"),
        "GER" to ("#000000" to "#DD0000"),
        "POR" to ("#006600" to "#FF0000"),
        "NED" to ("#F36C21" to "#FFFFFF"),
        "ITA" to ("#0066CC" to "#FFFFFF"),
        "BEL" to ("#000000" to "#FDDA24"),
        "CRO" to ("#FF0000" to "#FFFFFF"),
        "URU" to ("#74ACDF" to "#FFFFFF"),
        "COL" to ("#FCD116" to "#003893"),
        "MEX" to ("#006847" to "#FFFFFF"),
        "USA" to ("#FFFFFF" to "#3C3B6E"),
        "JPN" to ("#0000FF" to "#FFFFFF"),
        "KOR" to ("#FFFFFF" to "#CD2E3A"),
        "DEN" to ("#C60C30" to "#FFFFFF"),
        "SUI" to ("#D52B1E" to "#FFFFFF"),
        "POL" to ("#FFFFFF" to "#DC143C"),
        "TUR" to ("#E30A17" to "#FFFFFF"),
        "AUS" to ("#FFCD00" to "#00843D"),
        "KSA" to ("#006C35" to "#FFFFFF"),
        "QAT" to ("#8A1538" to "#FFFFFF"),
        "TUN" to ("#E70013" to "#FFFFFF"),
        "ALG" to ("#006233" to "#FFFFFF"),
        "MLI" to ("#14B53A" to "#FCD116"),
        "RSA" to ("#007A4D" to "#FFB612"),
        "COD" to ("#007FFF" to "#FCD116"),
        "BFA" to ("#EF2B2D" to "#009E49"),
        "GUI" to ("#CE1126" to "#FCD116"),
        "ZAM" to ("#198A00" to "#EF7D00"),
        "SEN" to ("#00853F" to "#FDEF42"),
        "NGA" to ("#008751" to "#FFFFFF"),
        "EGY" to ("#CE1126" to "#FFFFFF"),
        "MAR" to ("#C1272D" to "#006233"),
        "CMR" to ("#007A5E" to "#CE1126"),
        "GHA" to ("#006B3F" to "#FCD116"),
        "CIV" to ("#F77F00" to "#FFFFFF"),
        "UGA" to ("#000000" to "#FCDC04"),
        "KEN" to ("#000000" to "#CE1126"),
        "ETH" to ("#078930" to "#FCDD09"),
        "ANG" to ("#DA291C" to "#000000"),
        "TAN" to ("#00A3DD" to "#FFD100"),
        "ZIM" to ("#006400" to "#FFD200"),
        "SDN" to ("#D21034" to "#FFFFFF"),
        "LBY" to ("#239E46" to "#000000"),
        "CGO" to ("#009543" to "#FBDE4A"),
        "GAB" to ("#009E60" to "#FCD116"),
        "EQG" to ("#3E9A00" to "#FFFFFF"),
        "CPV" to ("#003893" to "#CF2027"),
        "MOZ" to ("#009739" to "#FFD100"),
        "NAM" to ("#003580" to "#D21034"),
        "BOT" to ("#6DA9D2" to "#000000"),
        "MWI" to ("#000000" to "#CE1126"),
        "RWA" to ("#00A1DE" to "#FAD201"),
        "BDI" to ("#CE1126" to "#1EB53A"),
        "SOM" to ("#4189DD" to "#FFFFFF"),
        "SSD" to ("#078930" to "#000000"),
        "BEN" to ("#008751" to "#FCD116"),
        "TOG" to ("#006A4E" to "#FFCE00"),
        "NIG" to ("#E05206" to "#FFFFFF"),
        "CHA" to ("#002664" to "#C60C30"),
        "CTA" to ("#003082" to "#FFCE00"),
        "SLE" to ("#1EB53A" to "#FFFFFF"),
        "LBR" to ("#BF0A30" to "#FFFFFF"),
        "GAM" to ("#CE1126" to "#0C1C8C"),
        "GNB" to ("#CE1126" to "#FCD116"),
        "MTN" to ("#006233" to "#FFC400"),
        "LES" to ("#00247D" to "#FFFFFF"),
        "SWZ" to ("#3E5EB9" to "#FFD900"),
        "COM" to ("#3A75C4" to "#FFC61E"),
        "MAD" to ("#FC3D32" to "#FFFFFF"),
        "MRI" to ("#EA2839" to "#1A206D"),
        "SEY" to ("#003F87" to "#FCD856"),
        "DJI" to ("#6AB2E7" to "#12AD2B"),
        "ERI" to ("#12AD2B" to "#4189DD"),
        "KVX" to ("#244AA5" to "#D0A650"),
        "IRN" to ("#239F40" to "#DA0000"),
        "IRQ" to ("#CE1126" to "#000000"),
        "UAE" to ("#000000" to "#00732F"),
        "UZB" to ("#1EB53A" to "#0099B5"),
        "CHI" to ("#D52B1E" to "#0039A6"),
        "PER" to ("#D91023" to "#FFFFFF"),
        "PAR" to ("#D52B1E" to "#0038A8"),
        "ECU" to ("#FFD100" to "#034EA2"),
        "VEN" to ("#FFCC00" to "#00247D"),
        "BOL" to ("#D52B1E" to "#F9E300"),
        "CAN" to ("#FF0000" to "#FFFFFF"),
        "CRC" to ("#002B7F" to "#FFFFFF"),
        "JAM" to ("#000000" to "#FED100"),
        "HON" to ("#0073CF" to "#FFFFFF"),
        "PAN" to ("#DA121A" to "#072357"),
        "SCO" to ("#005EB8" to "#FFFFFF"),
        "WAL" to ("#C8102E" to "#FFFFFF"),
        "IRL" to ("#169B62" to "#FFFFFF"),
        "NOR" to ("#BA0C2F" to "#00205B"),
        "SWE" to ("#006AA7" to "#FECC00"),
        "AUT" to ("#ED2939" to "#FFFFFF"),
        "UKR" to ("#0057B7" to "#FFD700"),
        "SRB" to ("#C6363C" to "#0C4076"),
        "CZE" to ("#D7141A" to "#11457E"),
        "HUN" to ("#436F4D" to "#FFFFFF"),
        "GRE" to ("#0D5EAF" to "#FFFFFF"),
        "ROU" to ("#002B7F" to "#FCD116"),
        "RUS" to ("#0039A6" to "#D52B1E"),
        "FIN" to ("#FFFFFF" to "#002F6C"),
        "ISL" to ("#02529C" to "#FFFFFF"),
        "BIH" to ("#002F6C" to "#FECB00"),
        "SVK" to ("#EE1C25" to "#0B4EA2"),
        "SVN" to ("#005DA4" to "#FFFFFF"),
        "ALB" to ("#E41E20" to "#000000"),
        "MKD" to ("#D20000" to "#FFE600"),
        "MNE" to ("#C40308" to "#FFB800"),
        "GEO" to ("#FFFFFF" to "#FF0000"),
        "ISR" to ("#0038B8" to "#FFFFFF")
    )

    private val RATINGS: Map<String, Int> = mapOf(
        "BRA" to 92, "ARG" to 91, "FRA" to 90, "ENG" to 88, "ESP" to 88,
        "GER" to 87, "POR" to 87, "NED" to 86, "ITA" to 86, "BEL" to 85,
        "CRO" to 83, "URU" to 82, "COL" to 81, "MEX" to 80, "USA" to 79,
        "JPN" to 80, "KOR" to 79, "DEN" to 81, "SUI" to 79, "POL" to 79,
        "TUR" to 78, "MAR" to 82, "SEN" to 82, "NGA" to 80, "EGY" to 79,
        "CMR" to 78, "GHA" to 77, "CIV" to 78, "ALG" to 78, "TUN" to 76,
        "RSA" to 74, "MLI" to 77, "BFA" to 75, "COD" to 76, "UGA" to 74,
        "ZAM" to 73, "KEN" to 72, "GUI" to 75, "GAB" to 75, "CPV" to 73,
        "AUS" to 74, "IRN" to 78, "KSA" to 73, "QAT" to 72, "IRQ" to 74,
        "UAE" to 74, "UZB" to 74, "CHI" to 78, "PER" to 76, "PAR" to 77,
        "ECU" to 77, "VEN" to 74, "BOL" to 72, "CAN" to 76, "CRC" to 74,
        "JAM" to 74, "HON" to 73, "PAN" to 72, "SCO" to 76, "WAL" to 77,
        "IRL" to 75, "NOR" to 79, "SWE" to 78, "AUT" to 79, "UKR" to 78,
        "SRB" to 78, "CZE" to 77, "HUN" to 76, "GRE" to 76, "ROU" to 76,
        "RUS" to 78, "FIN" to 74, "ISL" to 74, "BIH" to 75, "SVK" to 74,
        "SVN" to 74, "ALB" to 74, "MKD" to 73, "MNE" to 72, "GEO" to 75,
        "ISR" to 74, "CYP" to 72, "KAZ" to 71
    )

    val all: List<CountryInfo> by lazy {
        RAW.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size >= 3) CountryInfo(p[0].trim(), p[1].trim(), p[2].trim()) else null
        }
    }

    fun byCode(code: String): CountryInfo? =
        all.firstOrNull { it.code.equals(code, true) }

    fun ratingFor(code: String): Int {
        val up = code.uppercase()
        RATINGS[up]?.let { return it }
        val h = (up.hashCode() and 0x7fffffff) % 7
        return (68 + h).coerceIn(64, 76)
    }

    fun colorPair(info: CountryInfo): Pair<Color, Color> {
        COLORS[info.code.uppercase()]?.let { (a, b) ->
            return parseHex(a) to parseHex(b)
        }
        val h = info.name.hashCode()
        val r = (((h shr 16) and 0xFF) / 255f) * 0.5f + 0.3f
        val g = (((h shr 8) and 0xFF) / 255f) * 0.5f + 0.3f
        val b = ((h and 0xFF) / 255f) * 0.5f + 0.3f
        return Color(r, g, b, 1f) to Color.WHITE
    }

    private fun parseHex(hex: String): Color {
        val h = hex.trim().removePrefix("#")
        val padded = when (h.length) { 6 -> "${h}FF"; 8 -> h; else -> "FFFFFFFF" }
        return Color.valueOf(padded).cpy()
    }
}
