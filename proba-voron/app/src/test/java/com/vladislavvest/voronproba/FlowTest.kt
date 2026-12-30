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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowVpnService
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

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
    private lateinit var c: ActivityController<MainActivity>

    @Before fun start() {
        shadowOf(cm).clearAllNetworks()
        ShadowVpnService.setPrepareResult(null)
        Phone.site = { "нет сети" }
        Crow.pace = 0.1
        Crow.start(ctx)
        Crow.restart(ctx, forget = true)
    }

    private fun launch() {
        c = Robolectric.buildActivity(MainActivity::class.java).setup()
        a = c.get()
    }

    private fun views(v: View = a.window.decorView): List<View> =
        listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun has(t: String) = views().any { it is TextView && it.text.contains(t) }
    private fun press(t: String) = run {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1)) // защита от случайного второго нажатия
        tap(t)
    }
    private fun tap(t: String) { views().filterIsInstance<Button>().first { it.text == t }.performClick() }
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

    private fun askAndroid(): Intent = Intent("consent").also { ShadowVpnService.setPrepareResult(it) }

    private fun toVpnAsk() {
        wifi.setWifiEnabled(true); vpnOn()
        launch(); press("Начать"); press("Пропустить"); idle()
        assertTrue(has("Можно выключить VPN?"))
    }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Весь путь: ворон сам переходит дальше, когда видит, что шаг сделан. */
    @Test fun wholeWalk() {
        wifi.setWifiEnabled(true)
        launch(); shot("1_home"); press("Начать")
        assertTrue(has("Шаг 1 из 4")); shot("2_step1")
        wifi.setWifiEnabled(false); Crow.refresh()
        assertTrue(has("Шаг 2 из 4")); shot("3_step2")
        press("Включи вайфай")
        await("Шаг 3 из 4", 30); shot("4_step3")
        assertTrue(wifi.isWifiEnabled)
        val ask = askAndroid(); vpnOn(); Crow.refresh()
        assertTrue(has("Шаг 4 из 4"))
        await("VPN включён", 5); shot("5_step4")
        press("Да")
        shadowOf(cm).removeNetwork(vpnNet)
        shadowOf(a).receiveResult(ask, Activity.RESULT_OK, null)
        await("Я отключил VPN!", 10); shot("6_work")
        await("Всё, проверил!", 30); shot("7_done")
        assertTrue(has("VPN: получилось!") && has("Вайфай: получилось!"))
        press("Скопировать отчёт")
        assertTrue(Crow.report().contains("Ответ на вопрос: ОК"))
    }

    @Test fun noMeansNo() {
        askAndroid(); toVpnAsk(); press("Нет"); await("ты не разрешил", 5)
        assertEquals(null, shadowOf(a).nextStartedActivityForResult)
    }

    /** Итог не пропадает, даже если окно закрыли посреди проверки или приложение выгрузили. */
    @Test fun resultSurvivesClosedWindowAndRestart() {
        val ask = askAndroid(); toVpnAsk(); press("Да")
        shadowOf(cm).removeNetwork(vpnNet)
        shadowOf(a).receiveResult(ask, Activity.RESULT_OK, null)
        await("Я отключил VPN!", 10)
        c.pause().stop().destroy()
        val end = System.currentTimeMillis() + 20_000
        while (Crow.stage != Stage.DONE && System.currentTimeMillis() < end) { idle(); Thread.sleep(50) }
        launch()
        assertTrue(has("Всё, проверил!"))
        Crow.restart(ctx, forget = false); idle()
        launch()
        assertTrue(has("VPN: получилось!"))
    }

    @Test fun killedInTheMiddleSaysSo() {
        askAndroid(); toVpnAsk(); press("Да")
        Crow.restart(ctx, forget = false); idle()
        launch()
        assertTrue(has("меня прервали"))
    }

    @Test fun refusedAndStrayTap() {
        val ask = askAndroid(); toVpnAsk(); press("Да")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        shadowOf(a).receiveResult(ask, Activity.RESULT_CANCELED, null)
        await("не нажали «ОК»", 5); shot("8_refused")
        tap("Проверить ещё раз")
        assertTrue(has("Всё, проверил!"))
        press("Проверить ещё раз")
        assertTrue(has("Шаг 1 из 4"))
    }

    @Test fun alwaysOnRefusesByItself() {
        val ask = askAndroid(); toVpnAsk(); press("Да")
        shadowOf(a).receiveResult(ask, Activity.RESULT_CANCELED, null)
        await("Постоянная VPN", 5)
    }

    @Test fun vpnWasTheProblem() {
        val ask = askAndroid(); toVpnAsk()
        val end = System.currentTimeMillis() + 10_000
        while (Crow.net == null && System.currentTimeMillis() < end) { idle(); Thread.sleep(50) }
        press("Да")
        Phone.site = { Phone.OK }
        shadowOf(cm).removeNetwork(vpnNet)
        shadowOf(a).receiveResult(ask, Activity.RESULT_OK, null)
        await("похоже, мешал он", 30)
    }

    @Test fun vpnStays() {
        toVpnAsk(); press("Да")
        await("VPN так и работает", 30)
    }

    @Test fun vpnComesBackAtOnce() {
        val ask = askAndroid(); toVpnAsk(); press("Да")
        shadowOf(cm).removeNetwork(vpnNet)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        val again = ShadowNetwork.newInstance(78)
        shadowOf(cm).addNetwork(again, null); shadowOf(cm).setNetworkCapabilities(again, caps)
        shadowOf(a).receiveResult(ask, Activity.RESULT_OK, null)
        await("сам включился снова", 30)
    }

    @Test fun lostAnswerDoesNotHang() {
        askAndroid(); toVpnAsk(); press("Да")
        c.pause().resume()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        await("Всё, проверил!", 5)
    }
}
