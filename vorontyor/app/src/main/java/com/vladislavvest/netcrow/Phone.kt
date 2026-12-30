package com.vladislavvest.netcrow

/** Что телефон знает о связи. Название сети и место не читаем. */
data class Seen(
    val wifiOn: Boolean = false,
    val wifiConnected: Boolean = false,
    /** Android сам проверил, что через вайфай есть интернет. */
    val wifiChecked: Boolean = false,
    /** Сеть просит войти на своей странице, как в кафе. */
    val portal: Boolean = false,
    /** Номер VPN-подключения или пусто. Сменился, значит, VPN поднялся заново. */
    val vpnId: String = "",
    val airplane: Boolean = false,
    val sim: Boolean = false,
    val roaming: Boolean = false,
    val mobileData: Boolean = false,
    val mobileConnected: Boolean = false,
    /** То же про мобильный: Android проверил, что через него есть интернет. */
    val mobileChecked: Boolean = false,
    /** Личный DNS, вписанный в телефон руками. */
    val ownDns: Boolean = false,
) {
    val vpn get() = vpnId.isNotEmpty()
    /** Под VPN сам интернет есть, значит, подвёл именно VPN. Отметка бывает старой, поэтому «похоже». */
    val vpnToBlame get() = vpn && (wifiChecked || mobileChecked)
    /** Интернет идёт через мобильный, а вайфай не помогает. */
    val onMobile get() = mobileChecked && !wifiChecked
    /** Что с вайфаем, словами для человека. */
    val wifiWords get() = if (!wifiOn) "Вайфай выключен." else if (wifiConnected) "Вайфай подключён, но интернета в нём нет." else "Вайфай не подключён."
    val anyNetwork get() = wifiConnected || mobileConnected
}

/** LIMITED: российские сайты открываются, а остальные нет. */
enum class Link { FULL, LIMITED, NONE }

/** Что сказать сразу, как открыли приложение. net = проверка сайтов через вайфай, null = ещё не знаем. */
data class Hello(val title: String, val body: String, val wifi: Boolean = false, val fine: Boolean = false)

private const val GO = "Один раз коротко коснись большой кнопки"

fun hello(s: Seen, net: Boolean?): Hello {
    val dead = s.wifiConnected && net == false
    val mobile = s.mobileChecked && (dead || !s.wifiConnected)
    val words = s.copy(wifiChecked = !dead && s.wifiChecked).wifiWords
    return when {
        s.vpn -> Hello("Нет интернета?", (if (mobile) "Сейчас интернет мобильный. $words " else "") + "$GO, и я всё проверю.")
        mobile -> Hello("Сейчас интернет мобильный", "$words Если ты дома, могу его починить. $GO.", wifi = true)
        s.airplane -> Hello("Включён режим полёта", "$GO, и я подскажу, что делать.")
        dead -> Hello("Вайфай есть, интернета нет", "$GO, и я найду, что сломалось.")
        s.wifiConnected && net == true -> Hello("Интернет есть", "Вайфай работает, всё в порядке.", fine = true)
        s.wifiConnected -> Hello("Нет интернета?", "Смотрю, как там вайфай…")
        !s.wifiOn -> Hello("Вайфай выключен", "$GO, и я сам его включу.")
        else -> Hello("Вайфай не подключён", "$GO, и я всё проверю.")
    }
}

data class Check(val link: Link, val slow: Boolean = false, val why: String = "")

enum class Consent { YES, NO, REFUSED_BY_PHONE }

/** Телефон глазами ворона. В тестах вместо него поддельный. */
interface Phone {
    fun look(): Seen
    /** true = телефон принял просьбу. Что вышло на деле, смотрим через look(). */
    fun setWifi(on: Boolean): Boolean
    /** Одна проверка сайтов, до 8 секунд. */
    fun sites(): Check
    /** Есть ли интернет именно через вайфай, даже если телефон ушёл на мобильный. До 5 секунд, null = не понять. */
    fun wifiAlive(): Boolean? = null
    /** Верны ли часы: спрашиваем точное время, до 3 секунд. true = сбиты. */
    fun findClock(): Boolean = false
    /** То же, но сразу, по уже известному точному времени. */
    fun clockWrong(): Boolean = false
    /** Сегодняшнее число и время словами, если точное время известно. */
    fun today(): String = ""
    /** Отвечает ли сам роутер. null = не понять. */
    fun router(): Boolean?
    /** Включить на секунду свой пустой VPN. "ok" или причина. */
    fun ownVpn(): String
}
