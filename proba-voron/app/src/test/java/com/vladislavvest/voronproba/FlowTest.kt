package com.vladislavvest.voronproba

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowVpnService
import java.io.File
import java.io.FileOutputStream

/** Порядок экранов на поддельном телефоне. Настоящие вайфай и VPN так не проверить, только на телефоне. */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w360dp-h760dp-xhdpi")
class FlowTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val wifi = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val vpnNet = ShadowNetwork.newInstance(77)
    private lateinit var a: MainActivity

    @Before fun start() {
        shadowOf(cm).clearAllNetworks()
        ShadowVpnService.setPrepareResult(null)
    }

    private fun launch() { a = Robolectric.buildActivity(MainActivity::class.java).setup().get() }

    private fun views(v: View = a.window.decorView): List<View> =
        listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun has(t: String) = views().any { it is TextView && it.text.contains(t) }
    private fun press(t: String) = views().filterIsInstance<Button>().first { it.text == t }.performClick()
    private fun await(t: String, sec: Int) {
        val end = System.currentTimeMillis() + sec * 1000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (has(t)) return
            Thread.sleep(100)
        }
        throw AssertionError("нет «$t», есть: " + views().filterIsInstance<TextView>().map { it.text })
    }
    private fun shot(name: String) {
        val dir = File(System.getenv("SHOTS") ?: return)
        shadowOf(Looper.getMainLooper()).idle()
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun vpnOn() {
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        shadowOf(cm).addNetwork(vpnNet, null)
        shadowOf(cm).setNetworkCapabilities(vpnNet, caps)
    }

    @Test fun wifiTurnsOn() {
        wifi.setWifiEnabled(false)
        launch(); shot("1_home")
        press("Включи вайфай"); shot("2_wifi_work")
        await("Получилось!", 90); shot("3_wifi_ok")
        assertTrue(wifi.isWifiEnabled)
    }

    @Test fun wifiAlreadyOn() {
        wifi.setWifiEnabled(true)
        launch(); press("Включи вайфай")
        assertTrue(has("Вайфай уже включён"))
    }

    @Test fun vpnAsksFirstAndNoTouchesNothing() {
        vpnOn(); launch(); press("Отключи VPN")
        assertTrue(has("Можно выключить VPN?")); shot("4_vpn_ask")
        press("Нет")
        assertTrue(has("Что проверим?"))
        assertEquals(null, shadowOf(a).nextStartedActivityForResult)
    }

    @Test fun vpnGoesAwayAfterConsent() {
        vpnOn()
        val ask = Intent("consent"); ShadowVpnService.setPrepareResult(ask)
        launch(); press("Отключи VPN"); press("Да")
        shadowOf(cm).removeNetwork(vpnNet)
        shadowOf(a).receiveResult(ask, Activity.RESULT_OK, null)
        await("Получилось!", 60); shot("5_vpn_ok")
    }

    @Test fun vpnRefused() {
        vpnOn()
        val ask = Intent("consent"); ShadowVpnService.setPrepareResult(ask)
        launch(); press("Отключи VPN"); press("Да")
        shadowOf(a).receiveResult(ask, Activity.RESULT_CANCELED, null)
        assertTrue(has("Не получилось")); shot("6_vpn_no")
        press("Попробовать ещё раз"); assertTrue(has("Можно выключить VPN?"))
    }

    @Test fun vpnStays() {
        vpnOn(); launch(); press("Отключи VPN"); press("Да")
        await("VPN всё ещё включён", 60)
    }
}
