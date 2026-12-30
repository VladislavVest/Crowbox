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
    val anyNetwork get() = wifiConnected || mobileConnected
}

/** LIMITED: российские сайты открываются, а остальные нет. */
enum class Link { FULL, LIMITED, NONE }

data class Check(val link: Link, val slow: Boolean = false, val why: String = "")

enum class Consent { YES, NO, REFUSED_BY_PHONE }

/** Телефон глазами ворона. В тестах вместо него поддельный. */
interface Phone {
    fun look(): Seen
    /** true = телефон принял просьбу. Что вышло на деле, смотрим через look(). */
    fun setWifi(on: Boolean): Boolean
    /** Одна проверка сайтов, до 8 секунд. */
    fun sites(): Check
    /** Отвечает ли сам роутер. null = не понять. */
    fun router(): Boolean?
    /** Включить на секунду свой пустой VPN. "ok" или причина. */
    fun ownVpn(): String
}
