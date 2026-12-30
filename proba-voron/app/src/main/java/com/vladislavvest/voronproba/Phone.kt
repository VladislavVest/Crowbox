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
)

data class Net(val yandex: Boolean, val wikipedia: Boolean) {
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
            airplane = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            mobileData = try {
                (ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).isDataEnabled
            } catch (_: Exception) {
                null
            },
        )
    }

    /** true = телефон принял просьбу. Включился ли вайфай на самом деле, смотрим отдельно. */
    @Suppress("DEPRECATION")
    fun askWifiOn(): Boolean = wifi.setWifiEnabled(true)

    /** Открываются ли сайты. Долгий вызов, только не из главного потока. */
    fun internet(): Net {
        val ya = pool.submit<Boolean> { opens("https://ya.ru/") }
        val wiki = pool.submit<Boolean> { opens("https://www.wikipedia.org/") }
        val until = System.nanoTime() + 8_000_000_000
        return Net(ya.within(until), wiki.within(until))
    }

    private fun Future<Boolean>.within(until: Long) = try {
        get(maxOf(1L, until - System.nanoTime()), TimeUnit.NANOSECONDS)
    } catch (_: Exception) {
        cancel(true)
        false
    }

    private fun opens(url: String): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        c.requestMethod = "HEAD"
        c.instanceFollowRedirects = false
        c.useCaches = false
        try {
            c.responseCode > 0
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        false
    }
}
