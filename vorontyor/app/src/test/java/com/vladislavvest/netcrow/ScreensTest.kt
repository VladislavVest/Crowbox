package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowVpnService
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** Окно и движок вместе. Поломки по одной проверяет DoctorTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w360dp-h760dp-xhdpi")
class ScreensTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private lateinit var c: ActivityController<MainActivity>
    private var seen = Seen()
    private var net: () -> Link = { Link.NONE }

    private val fake = object : Phone {
        override fun look() = seen
        override fun setWifi(on: Boolean): Boolean { seen = seen.copy(wifiOn = on, wifiConnected = on); return true }
        override fun sites() = Check(net())
        override fun router() = true
        override fun wifiAlive() = if (seen.wifiConnected) net() == Link.FULL else null
        override fun ownVpn() = "ok"
    }

    @Before fun clean() {
        ctx.getSharedPreferences("crow", 0).edit().clear().putBoolean("setup_done", true).commit()
        Engine.phone = fake
        Engine.load(ctx)
        Update.fresh = null; Update.quiet = true
        ShadowVpnService.setPrepareResult(null)
    }

    private fun launch() { c = Robolectric.buildActivity(MainActivity::class.java).setup(); idle() }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun views(v: View): List<View> =
        listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun texts(a: Activity = c.get()) = views(a.window.decorView).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun has(t: String) = texts().any { it.contains(t) }
    private fun press(t: String) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        views(c.get().window.decorView).filterIsInstance<Button>().first { it.text.toString() == t }.performClick()
        idle()
    }
    private fun await(t: String, sec: Int = 20) {
        val end = System.currentTimeMillis() + sec * 1000
        while (System.currentTimeMillis() < end) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle()
            if (has(t)) return
            Thread.sleep(30)
        }
        throw AssertionError("нет «$t», есть ${texts()}")
    }
    private fun shot(name: String, a: Activity = c.get(), whole: Boolean = false) {
        val dir = File(System.getenv("SHOTS") ?: return)
        idle()
        val v = if (whole) views(a.window.decorView).filterIsInstance<android.widget.ScrollView>().first().getChildAt(0) else a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        if (whole) cv.drawColor(0xFFF1E4CC.toInt())
        v.draw(cv)
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun wholeRepairWithVpn() {
        seen = Seen(wifiOn = false, vpnId = "7")
        net = { if (seen.wifiConnected && !seen.vpn) Link.FULL else Link.NONE }
        val ask = Intent("consent"); ShadowVpnService.setPrepareResult(ask)
        launch(); press("Починить")
        await("Можно выключить VPN?")
        press("Да, выключи")
        val end = System.currentTimeMillis() + 5_000
        while (!Engine.consentPending && System.currentTimeMillis() < end) { idle(); Thread.sleep(20) }
        assertTrue(Engine.consentPending)
        seen = seen.copy(vpnId = "")
        shadowOf(c.get()).receiveResult(ask, Activity.RESULT_OK, null)
        await("Обычный интернет работает")
        assertTrue(has("Сломался VPN"))
        assertTrue(texts().contains("Написать другу")); shot("51_vpn")
        press("Открыть Яндекс")
        assertEquals("https://ya.ru", shadowOf(c.get()).nextStartedActivity.dataString)
        // итог переживает и закрытое окно, и выгрузку
        c.pause().stop().destroy()
        Engine.load(ctx); launch()
        assertTrue(has("Сломался VPN"))
        press("Спасибо")
        assertTrue(texts().contains("Починить"))
        assertTrue(Engine.report().contains("Разрешение на VPN: YES"))
    }

    @Test fun backStopsAndNothingLeaks() {
        seen = Seen(wifiOn = true, wifiConnected = true, vpnId = "7")
        launch(); press("Починить"); await("Можно выключить VPN?")
        @Suppress("DEPRECATION") c.get().onBackPressed()
        idle(); Thread.sleep(700); idle()
        assertTrue(texts().contains("Починить"))
    }

    @Test fun killedInTheMiddle() {
        seen = Seen(wifiOn = true, wifiConnected = true, vpnId = "7")
        launch(); press("Починить"); await("Можно выключить VPN?")
        Engine.load(ctx); launch()
        assertTrue(has("Меня прервали"))
    }

    @Test fun helperAndProvider() {
        Engine.prefs.helper = "Ира"; Engine.prefs.helperPhone = "+70000000000"
        Engine.prefs.ispPhone = "88000000000"; Engine.prefs.contract = "12345"
        launch()
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Выключили и включили, но красная лампочка горит. Похоже, авария у провайдера или повреждён провод.\n\nПровайдеру скажи так: «Интернета нет, роутер перезагружали, горит красная лампочка».", "Нет интернета. Роутер перезагружали, горит красная лампочка.", isp = true, say = "Интернета нет, роутер перезагружали, горит красная лампочка"), Engine.now()))
        shot("20_fail")
        press("Позвонить провайдеру"); assertTrue(has("зелёной трубки") && has("Оператор")); shot("24_call")
        press("Набрать номер")
        assertEquals(Intent.ACTION_DIAL, shadowOf(c.get()).nextStartedActivity.action)
        press("Назад"); press("Написать другу\nИра"); shot("25_sms"); press("Открыть сообщение")
        val sms = shadowOf(c.get()).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("Нет интернета. Роутер перезагружали, горит красная лампочка.", sms.getStringExtra("sms_body"))
        press("Назад"); press("Позвонить другу\nИра"); press("Набрать номер")
        assertEquals("tel:%2B70000000000", shadowOf(c.get()).nextStartedActivity.dataString)
        c.pause().resume(); idle()
        assertTrue("кнопка никуда не девается", texts().contains("Написать другу\nИра"))
    }

    @Test fun soundsFollowEventsAndSilence() {
        launch(); Sounds.last = null
        fun heard(s: Stage): Snd? { Sounds.last = null; ShadowSystemClock.advanceBy(Duration.ofSeconds(3)); Engine.show(s); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); return Sounds.last?.first }
        val work = { Stage.Work(Pic.WAIT, "t", "b", 0, 0) }
        assertEquals(Snd.START, heard(work())); assertEquals(Snd.STEP, heard(work()))
        assertEquals(Snd.FIXED, heard(Stage.Done(Outcome(true, "t", "b"), 0)))
        c.pause().resume(); assertEquals("вернулись в окно: второй раз не звучит", Snd.FIXED, Sounds.last?.first)
        assertEquals(Snd.FAIL, heard(Stage.Done(Outcome(false, "t", "b"), 0)))
        ctx.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
        assertNull(heard(Stage.Done(Outcome(true, "t", "b"), 0)))
        ctx.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
        Engine.prefs.sounds = false
        assertNull(heard(Stage.Done(Outcome(true, "t", "b"), 0)))
    }

    @Test fun soundPicker() {
        val s = Robolectric.buildActivity(SoundsActivity::class.java).setup()
        idle()
        views(s.get().window.decorView).filterIsInstance<Button>().filter { it.text == "3" }[3].performClick()
        assertEquals(Snd.FIXED to 3, Sounds.last)
        assertEquals(3, Engine.prefs.sound(Snd.FIXED))
        idle(); shot("50_sounds", s.get(), whole = true)
    }

    /** Состояние вайфая видно сразу и меняется само, без нажатий. */
    @Test fun wifiStateIsSaidAtOnce() {
        val on = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true, sim = true)
        val lte = Seen(wifiOn = true, sim = true, mobileData = true, mobileConnected = true, mobileChecked = true)
        seen = on; net = { Link.FULL }
        launch(); await("Интернет есть")
        net = { Link.NONE } // выдернули шнур, а отметка Android ещё старая
        await("Вайфай есть, интернета нет", 30); shot("61_dead")
        seen = lte
        await("Сейчас интернет мобильный"); assertTrue(has("Вайфай не подключён")); shot("60_mobile")
        seen = lte.copy(wifiConnected = true)
        await("Вайфай подключён, но интернета в нём нет")
        seen = Seen(sim = true); await("Вайфай выключен")
        seen = lte; await("Сейчас интернет мобильный")
        press("Починить вайфай"); await("Мы сейчас дома?", 90)
        Engine.home()
    }

    /** Роутер включили, пока на экране висел итог: ворон замечает сам. */
    @Test fun noticesInternetIsBack() {
        seen = Seen(wifiOn = true, wifiConnected = true)
        launch()
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Не помогло.", "Нет интернета."), Engine.now()))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(9)); idle(); Thread.sleep(100); idle()
        assertTrue("интернета ещё нет", has("Сам не справился"))
        net = { Link.FULL }
        await("Готово! Интернет работает", 30)
        assertEquals("Открыть Яндекс", views(c.get().window.decorView).filterIsInstance<Button>().first { it.isShown }.text)
        shot("62_back")
        // чиним вайфай, а сайты и так открываются через мобильный: рано радоваться
        seen = Seen(wifiOn = true, sim = true, mobileConnected = true, mobileChecked = true)
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Не помогло.", "Нет интернета.", needWifi = true), Engine.now()))
        repeat(40) { ShadowSystemClock.advanceBy(Duration.ofMillis(500)); idle(); Thread.sleep(10) }
        assertTrue(has("Сам не справился"))
        seen = seen.copy(wifiConnected = true)
        await("Готово! Вайфай работает", 30)
    }

    /** Гриб и ёлка отзываются, а кнопка и подложка поверх них нет. */
    @Test fun mushroomAndFirReact() {
        for ((t, y) in listOf(Theme.FOREST to 695, Theme.WINTER to 640, Theme.SPRING to 121, Theme.SUMMER to 680)) {
            Engine.prefs.theme = t; Engine.show(Stage.Home(Engine.now())); launch()
            val d = views(c.get().window.decorView).filterIsInstance<Drift>().first()
            fun touch(px: Int, py: Int) {
                val at = android.os.SystemClock.uptimeMillis()
                for (a in listOf(0, 1)) c.get().window.decorView.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at + a * 60, a, px * 2f, py * 2f, 0))
                idle()
            }
            d.frozen = 5f; Sounds.last = null
            touch(180, 690); assertNull("пустое место молчит", Sounds.last)
            // шляпка гриба: сверху экрана вычтена полоска состояния
            touch(when (t) { Theme.FOREST -> 33; Theme.WINTER -> 20; Theme.SPRING -> 28; else -> 23 }, y); assertEquals(Snd.TAP, Sounds.last?.first)
            for ((i, f) in listOf(5.1f, 5.4f, 6f, 6.9f, 7.8f).withIndex()) { d.frozen = f; d.invalidate(); shot("7${t.ordinal}_$i") }
        }
    }

    /** Мелких рывков нет: за кадр точка фона сдвигается чуть-чуть, а края куска и конец движения стоят на месте. */
    @Test fun springIsSmooth() {
        for (s in Air.entries.flatMap { it.spots }) {
            val o = FloatArray(2); val top = s.from(.5f, .1f)
            var px = 0f; var py = 0f; var k = 0f
            while (k <= Spot.LONG + .1f) {
                s.shift(top.first, top.second, k, o)
                assertTrue("рывок ${o[0] - px} ${o[1] - py} на $k", Math.hypot((o[0] - px).toDouble(), (o[1] - py).toDouble()) < 9)
                px = o[0]; py = o[1]; k += .016f
            }
            assertEquals(0f, px, .01f); assertEquals(0f, py, .01f)
        }
    }

    /** Маленький экран и самый крупный шрифт: слова не рвутся, до каждой кнопки можно докрутить. */
    @Config(qualifiers = "w320dp-h533dp-xhdpi", sdk = [33])
    @Test fun hugeFontSmallScreen() {
        val bad = ArrayList<String>()
        fun check(name: String) {
            if (!name.startsWith("83_")) shot(name, whole = true)
            for (v in views(c.get().window.decorView).filterIsInstance<TextView>().filter { it.isShown }) {
                val l = v.layout ?: continue
                for (i in 0 until l.lineCount - 1) { val e = l.getLineEnd(i); if (!v.text[e - 1].isWhitespace() && v.text[e - 1] != '-') bad += "$name: «${v.text}» рвётся" }
                if (l.height > v.height - v.totalPaddingTop - v.totalPaddingBottom + 1) bad += "$name: «${v.text}» обрезано"
            }
        }
        for (f in listOf(1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(f)
            Engine.prefs.theme = Theme.FOREST
            Engine.prefs.ispPhone = "88000000000"; Engine.prefs.helperPhone = "1"
            Engine.show(Stage.Home(Engine.now())); launch(); check("80_home_$f")
            Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Выключили и включили, но красная лампочка горит.", "Нет интернета.", isp = true), Engine.now())); idle(); check("81_fail_$f")
            Engine.show(Stage.Done(Outcome(true, "Обычный интернет работает", "Сломался VPN.", "Сломался VPN.", tell = true, wifi = true), Engine.now())); idle(); check("82_ok_$f")
            for ((id, q) in QUESTIONS) for (n in (if (q.help != null) listOf(Engine.HELP) else emptyList()) + (0 until maxOf(1, q.steps.size))) {
                Engine.show(Stage.Asking(q, Engine.now())); Engine.page = n; c.pause().resume(); idle(); check("83_${id}_$n")
            }
            Engine.show(Stage.Asking(Question(Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?", "Посмотри на коробочку с рожками.", yes = "Да, красная", no = "Нет", third = "Вообще ничего не горит"), Engine.now())); idle(); check("83_ask_$f")
        }
        for (w in listOf(null) + Word.entries) {
            val a = Robolectric.buildActivity(WordsActivity::class.java).setup(); idle()
            if (w != null) { views(a.get().window.decorView).first { it.isClickable && it.contentDescription == w.title }.performClick(); idle() }
            for (v in views(a.get().window.decorView).filterIsInstance<TextView>()) v.layout?.let { l ->
                for (i in 0 until l.lineCount - 1) if (l.getLineEnd(i).let { !v.text[it - 1].isWhitespace() && v.text[it - 1] != '-' }) bad += "$w: «${v.text}» рвётся"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Все настоящие вопросы Doctor, все шаги и запасные пути: видно кнопку, шаги листаются, на узком экране ничего не рвётся. */
    @Test fun everyQuestionStepByStep() {
        val all = QUESTIONS
        assertTrue("собрали не все: ${Ask.entries - all.keys}", all.size >= Ask.entries.size)
        launch()
        for ((id, q) in all) {
            Engine.show(Stage.Asking(q, Engine.now())); idle()
            shot("90_${id.ordinal}_0")
            for (i in 1 until q.steps.size) { assertTrue(has("Шаг $i из ${q.steps.size}")); press(q.steps[i - 1].next); if (id == Ask.ROUTER || id == Ask.PLUG) shot("90_${id.ordinal}_$i") }
            if (q.steps.size > 1) { press("Шаг назад"); assertTrue(has("Шаг ${q.steps.size - 1} из")); press(q.steps[q.steps.size - 2].next) }
            if (q.help != null) {
                press("Не получается"); assertTrue(has(q.help!!.take(20))); shot("90_${id.ordinal}_help")
                q.open?.let { assertTrue(texts().contains(it.first)) }; press("Вернуться назад"); assertTrue(has(q.title))
            }
        }
    }

    @Test fun prepare() {
        seen = Seen(wifiOn = true, wifiConnected = true)
        val a = Robolectric.buildActivity(PrepareActivity::class.java).setup()
        fun tap(t: String) { views(a.get().window.decorView).filterIsInstance<Button>().first { it.text == t }.performClick(); idle() }
        idle(); shot("95_prepare", a.get()); tap("Проверить вайфай")
        val end = System.currentTimeMillis() + 8_000
        while (texts(a.get()).none { it.contains("Ответ: можно") } && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); Thread.sleep(30); idle() }
        assertTrue(seen.wifiOn); tap("Дальше"); tap("Дать разрешение"); tap("Дальше")
        assertTrue(texts(a.get()).any { it.startsWith("Напоминание") }); tap("Пропустить")
        assertTrue(texts(a.get()).contains("Обновления")); tap("Пропустить")
        assertTrue(texts(a.get()).contains("Телефон готов")); assertTrue(Engine.prefs.prepared); shot("96_ready", a.get())
    }

    /** Перезагрузили телефон по просьбе ворона: он продолжает, а не говорит «Меня прервали». */
    @Test fun continuesAfterReboot() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        fun boots(n: Int) = android.provider.Settings.Global.putInt(ctx.contentResolver, "boot_count", n)
        boots(4); launch(); await("Интернет есть"); press("Не открывается что-то одно"); await("Что не открывается?")
        press("Сайт"); await("Загрузим сайт заново"); press("Нет, дальше"); press("Не открывается"); await("Перезагрузим телефон"); shot("99_reboot")
        boots(5); Engine.load(ctx); launch(); await("С возвращением!"); await("Телефон перезагрузился"); Thread.sleep(700) // прошлая починка успевает заметить, что её остановили
        press("Не открывается"); await("Телефон в порядке"); shot("99_sorry"); press("Написать другу"); press("Открыть сообщение")
        assertTrue(shadowOf(c.get()).nextStartedActivity.let { it.getStringExtra("sms_body") ?: "" }.contains("Телефон перезагрузили"))
    }

    /** Подсказка посреди починки показывает только нужные слова и возвращает на тот же шаг. */
    @Test fun wordsKeepTheStep() {
        launch(); Engine.show(Stage.Asking(QUESTIONS[Ask.ROUTER]!!, Engine.now())); idle(); press("Вижу вилку, дальше"); assertTrue(has("Шаг 2 из"))
        press("Что это такое?")
        val go = shadowOf(c.get()).nextStartedActivity
        val a = Robolectric.buildActivity(WordsActivity::class.java, go).setup(); idle()
        assertEquals(listOf("Роутер", "Коробочка с лампочками", "Перезагрузка", "Вернуться к починке"), texts(a.get()).drop(2))
        c.pause().resume(); idle(); assertTrue(has("Шаг 2 из"))
        Engine.home()
    }

    @Test fun wordsAreClear() {
        for ((n, t) in listOf(Theme.DAY, Theme.NIGHT, Theme.WINTER, Theme.SPRING, Theme.SUMMER, Theme.FOREST).withIndex()) {
            Engine.prefs.theme = t
            val a = Robolectric.buildActivity(WordsActivity::class.java).setup(); idle()
            shot("85_${t.name}", a.get(), whole = true)
            val w = Word.entries[n]
            views(a.get().window.decorView).first { it.isClickable && it.contentDescription == w.title }.performClick(); idle()
            assertTrue(texts(a.get()).contains(w.text)); shot("86_$n", a.get())
            views(a.get().window.decorView).filterIsInstance<Button>().first { it.text == "Понятно" }.performClick(); idle()
            assertTrue(texts(a.get()).contains("Что это такое?"))
            for (x in Word.entries.drop(6)) if (n == 0) { views(a.get().window.decorView).first { it.isClickable && it.contentDescription == x.title }.performClick(); idle(); shot("86_${x.ordinal}", a.get()); a.get().onBackPressed(); idle() }
        }
        assertEquals("1 минуту, 2 минуты, 11 минут, 21 секунду", listOf(count(1, "минуту", "минуты", "минут"), count(2, "минуту", "минуты", "минут"), count(11, "минуту", "минуты", "минут"), count(21, "секунду", "секунды", "секунд")).joinToString())
    }

    @Test fun recordsArePrivateAndShort() {
        Engine.prefs.helper = "Ира"; Engine.prefs.contract = "1234567"
        Engine.note("звонили Ира +7 900 123-45-67, договор 1234567, платить надо было 10 декабря")
        val r = Engine.report()
        assertTrue(r, listOf("Ира", "900", "1234567", "10 декабря").none { it in r })
        ctx.getSharedPreferences("crow", 0).edit().putString("log", """["${System.currentTimeMillis() - 31L * 86_400_000}|старое","${System.currentTimeMillis()}|новое"]""").commit()
        Engine.load(ctx)
        assertTrue(Engine.report().let { "новое" in it && "старое" !in it })
        repeat(60) { Engine.note("--- Починка. $it") }
        assertTrue(Engine.report().let { "Починка. 59" in it && "Починка. 5\n" !in it && it.lines().size == 50 })
        Engine.prefs.helper = "Друга"; Engine.load(ctx); assertEquals("", Engine.prefs.helper)
    }

    @Test fun tapOnCrowCaws() {
        launch(); Sounds.last = null
        views(c.get().window.decorView).first { it.contentDescription == "Ворон" }.performClick()
        assertEquals(Snd.CROW, Sounds.last?.first)
        assertEquals("и говорит фразу", 1, views(c.get().window.decorView).filterIsInstance<TextView>().count { it.isShown && it.text.toString() !in listOf("Вайфай выключен", "Починить", "Что это такое?") && !it.text.startsWith("Один раз") })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
    }

    @Test fun updates() {
        assertTrue(Update.newer("0.2.0", "0.1.9") && Update.newer("0.1.10", "0.1.9") && !Update.newer("0.1.0", "0.1.0") && !Update.newer("test", "0.1.0"))
        val j = """{"tag_name":"v0.2.0","assets":[{"browser_download_url":"https://github.com/VladislavVest/vorontyor/releases/download/v0.2.0/a.apk"}]}"""
        assertEquals("0.2.0", Update.parse(j, "0.1.0 (тест 5)")?.version); assertNull(Update.parse(j, "0.2.0"))
        assertNull(Update.parse(j.replace("VladislavVest", "someone"), "0.1.0"))
        assertNull("выпуск есть, а APK ещё собирается", Update.parse("""{"tag_name":"v0.2.0","assets":[]}""", "0.1.0"))
    }

    @Test fun updateIsOfferedAndExplained() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        Update.fresh = Update.Fresh("9.9.9", "https://github.com/x")
        launch(); await("Интернет есть"); press("Обновить ворона")
        assertTrue(has("Вышла версия 9.9.9") && has("вернись ко мне")); shot("97_update")
        press("Позже"); assertTrue(!has("Обновить ворона")); assertTrue(has("Интернет есть"))
        shadowOf(ctx.packageManager).setCanRequestPackageInstalls(true)
        Engine.prefs.updateLater = 0; c.pause().resume(); idle(); press("Обновить ворона"); assertTrue(texts().contains("Обновить")); shot("98_update")
        // установщик может прочитать только сам файл обновления
        Update.file(ctx).writeText("apk")
        val uri = android.net.Uri.parse("content://${ctx.packageName}.update/../../shared_prefs/crow.xml")
        assertEquals("apk", ctx.contentResolver.openInputStream(uri)!!.reader().readText())
        Update.fresh = null; Update.quiet = true
    }

    @Test fun tellsWhySilent() {
        launch()
        val a = ctx.getSystemService(android.media.AudioManager::class.java)
        a.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0); assertNull(Sounds.why())
        a.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0); assertTrue(Sounds.why()!!.contains("на нуле"))
        a.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT; assertTrue(Sounds.why()!!.contains("беззвучном"))
        a.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
    }

    @Test fun crowNeverRepeatsItself() {
        launch()
        var before = 0
        repeat(40) { Sounds.play(Snd.CROW); val n = Sounds.last!!.second; assertTrue(n != before); before = n }
    }

    @Test fun talkWithoutRepeats() {
        val t = Talk.from(ctx)
        val first = List(120) { t.next() }
        assertEquals("тёплых 40 на 80 смешных, все разные", 120, first.toSet().size)
        assertEquals(240, (first + List(120) { t.next() }).size)
    }

    @Test fun settingsAreSaved() {
        val s = Robolectric.buildActivity(SettingsActivity::class.java, Intent().putExtra(SettingsActivity.FIRST, true)).setup()
        val e = views(s.get().window.decorView).filterIsInstance<EditText>()
        listOf("Ира", "+70000000000", "01", "88000000000", "12345").forEachIndexed { i, x -> e[i].setText(x) }
        assertTrue(texts(s.get()).contains("Каждый месяц 1-го числа."))
        assertEquals("Введите имя", e[0].hint)
        idle(); shot("30_settings", s.get(), whole = true)
        s.pause()
        assertEquals("Ира", Engine.prefs.helper); assertEquals(1, Engine.payment.day); assertEquals("12345", Engine.prefs.contract)
        assertTrue(shadowOf(ctx.getSystemService(android.app.AlarmManager::class.java)).nextScheduledAlarm != null)
    }

    @Test fun pictures() {
        for ((i, t) in listOf(Theme.DAY, Theme.NIGHT, Theme.WINTER, Theme.FOREST, Theme.SPRING, Theme.SUMMER).withIndex()) {
            Engine.prefs.theme = t
            Engine.show(Stage.Home(Engine.now()))
            launch()
            views(c.get().window.decorView).filterIsInstance<Drift>().forEach { it.frozen = 5f }
            shot("0${i}_home")
            Engine.show(Stage.Asking(Question(Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай", "Телефон не даёт мне самому. Проведи пальцем с самого верха экрана вниз и нажми на значок вайфая.", no = "Не получается", open = "Открыть вайфай" to Open.WIFI), Engine.now()))
            c.get().demo!!.frozen = listOf(.3f, .45f, .75f, .62f, .3f, .75f)[i]
            shot("1${i}_shade")
        }
        Engine.prefs.theme = Theme.DAY
        launch()
        Engine.show(Stage.Asking(Question(Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?", "Посмотри на коробочку с рожками. И на вторую коробочку с лампочками, если она есть.", yes = "Да, красная", no = "Нет", third = "Вообще ничего не горит"), Engine.now()))
        shot("21_lamp")
        for ((n, p) in listOf(Pic.BOX, Pic.LIGHT, Pic.CABLE, Pic.PLUG, Pic.UNPLUG, Pic.BILL).withIndex()) {
            Engine.prefs.theme = Theme.entries[1 + n % 4]
            launch()
            Engine.show(Stage.Asking(Question(Ask.ROUTER, p, "Выключим и включим", "Выдерни из розетки коробочку с рожками. И вторую, с лампочками, если она есть. Сосчитай до десяти. Включи сначала ту, что с лампочками, потом с рожками.", yes = "Готово", no = "Не могу"), Engine.now()))
            shot("4$n")
        }
        Engine.prefs.theme = Theme.DAY; launch()
        Engine.show(Stage.Work(Pic.WAIT, "Коробочка просыпается…", "Это до трёх минут. Можно пока попить чаю.", Engine.now() + 131_000, Engine.now() - 49_000))
        shot("22_wait")
        Engine.show(Stage.Home(Engine.now())); idle()
        views(c.get().window.decorView).first { it.contentDescription == "Ворон" }.performClick()
        shot("23_talk")
    }
}
