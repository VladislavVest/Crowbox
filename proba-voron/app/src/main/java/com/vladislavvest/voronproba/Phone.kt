package com.vladislavvest.voronproba

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.Settings
import android.telephony.TelephonyManager
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/** Что телефон знает о связи. Название сети и место не читаем. */
data class Seen(
    val wifiOn: Boolean,
    val wifiConnected: Boolean,
    /** Android сам проверил, что через вайфай есть интернет. */
    val wifiChecked: Boolean,
    val vpn: Boolean,
    val airplane: Boolean,
    val mobileData: Boolean?,
    val mobileConnected: Boolean,
    /** Через что телефон ходит сейчас: сменилось, значит, сайты надо проверить заново. */
    val route: String,
)

/** why: почему не открылось, только для отчёта. */
data class Net(val yandex: Boolean, val wikipedia: Boolean, val why: String = "") {
    val any get() = yandex || wikipedia
}

class Phone(private val ctx: Context) {
    private val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }

    @Suppress("DEPRECATION")
    fun look(): Seen {
        val caps = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }
        val vpn = caps.any { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        val w = caps.filter {
            it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        return Seen(
            wifiOn = wifi.wifiState == WifiManager.WIFI_STATE_ENABLED,
            wifiConnected = w.isNotEmpty(),
            wifiChecked = w.any { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) },
            vpn = vpn,
            mobileConnected = caps.any {
                it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            },
            route = cm.activeNetwork?.toString().orEmpty(),
            airplane = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            mobileData = try {
                (ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).isDataEnabled
            } catch (_: Exception) {
                null
            },
        )
    }

    /** Номер VPN-подключения или пусто. Сменился, значит, VPN отключали и он поднялся заново. */
    @Suppress("DEPRECATION")
    fun vpnId(): String = cm.allNetworks.firstOrNull {
        cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }?.toString().orEmpty()

    /** true = телефон принял просьбу. Включился ли вайфай на самом деле, смотрим отдельно. */
    @Suppress("DEPRECATION")
    fun askWifiOn(): Boolean = wifi.setWifiEnabled(true)

    /** Открываются ли сайты. До 8 секунд, только не из главного потока. */
    fun internet(): Net {
        val ya = pool.submit<String> { site("https://ya.ru/") }
        val wiki = pool.submit<String> { site("https://www.wikipedia.org/") }
        val until = System.nanoTime() + 8_000_000_000
        val y = ya.within(until)
        val w = wiki.within(until)
        val why = listOfNotNull("Яндекс: $y".takeIf { y != OK }, "Википедия: $w".takeIf { w != OK }).joinToString(", ")
        return Net(y == OK, w == OK, why)
    }

    private fun Future<String>.within(until: Long): String = try {
        get(maxOf(1L, until - System.nanoTime()), TimeUnit.NANOSECONDS)
    } catch (_: Exception) {
        cancel(true)
        "нет ответа за 8 с"
    }

    companion object {
        const val OK = "ok"

        /** Подменяется в тестах. Возвращает OK или причину. */
        var site: (String) -> String = ::open

        private fun open(url: String): String = try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.requestMethod = "HEAD"
            c.instanceFollowRedirects = false
            c.useCaches = false
            try {
                if (c.responseCode > 0) OK else "пустой ответ"
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            e.javaClass.simpleName
        }
    }
}
