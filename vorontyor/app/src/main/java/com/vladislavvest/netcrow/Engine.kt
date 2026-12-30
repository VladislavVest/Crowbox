package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Что сейчас на экране. */
sealed class Stage {
    abstract val at: Long
    data class Home(override val at: Long) : Stage()
    data class Work(val pic: Pic, val title: String, val body: String, val until: Long, override val at: Long) : Stage()
    data class Asking(val q: Question, override val at: Long) : Stage()
    data class Done(val o: Outcome, override val at: Long) : Stage()
}

/**
 * Починка живёт отдельно от окна: окно можно закрыть или повернуть, а работа дойдёт до конца.
 * Итог хранится, пока человек сам его не закроет, даже если телефон выгрузил приложение.
 */
@SuppressLint("StaticFieldLeak") // хранит только applicationContext
object Engine {
    private lateinit var ctx: Context
    lateinit var prefs: Prefs
        private set
    lateinit var payment: Payment
        private set
    var phone: Phone? = null
    private val ui = Handler(Looper.getMainLooper())
    private val log = ArrayList<String>()

    var screen: Stage = Stage.Home(0)
        private set
    var onChange: (() -> Unit)? = null
    /** Окно, которое может показать вопрос Android про VPN. */
    var askSystem: ((Intent) -> Unit)? = null
        set(v) {
            field = v
            if (v != null) waitingIntent?.let { waitingIntent = null; askedAt = now(); v(it) }
        }

    /** Номер шага внутри вопроса, HELP = запасной путь. Новый экран начинает сначала. */
    var page = 0
    const val HELP = -1
    /** Человек ушёл в настройки по нашей кнопке: когда всё сделано, позовём его обратно. */
    var awaySince = 0L

    private class Stopped : RuntimeException()

    @Volatile private var run = 0
    private val answers = LinkedBlockingQueue<Act>()
    private val consents = LinkedBlockingQueue<Boolean>()
    private var waitingIntent: Intent? = null
    @Volatile private var askedAt = 0L

    private const val START = "--- Починка."
    val consentPending get() = askedAt > 0

    fun start(c: Context) {
        if (::ctx.isInitialized) return
        load(c)
    }

    /** Отдельно от start ради тестов: как будто приложение открыли заново. */
    fun load(c: Context) {
        run++
        ctx = c.applicationContext
        prefs = Prefs(ctx)
        payment = Payment(prefs.p)
        phone = phone ?: RealPhone(ctx)
        synchronized(log) {
            log.clear()
            prefs.p.getString("log", null)?.let { a -> JSONArray(a).let { j -> for (i in 0 until j.length()) log += j.getString(i) } }
            // записи старых сборок были без времени в начале
            log.replaceAll { if (it.substringBefore('|').toLongOrNull() == null) "${System.currentTimeMillis()}|$it" else it }
            tidy()
        }
        screen = Stage.Home(now())
        // имя из старой сборки, где его склоняли
        if (prefs.helper.lowercase() in listOf("друга", "другу")) prefs.helper = ""
        val again = prefs.p.getString("reboot", "")!!
        val boots = prefs.p.getInt("boots", 0)
        val vpnOff = prefs.p.getBoolean("reboot_vpn", false)
        prefs.p.edit().remove("reboot").apply()
        val saved = prefs.p.getString("result", null)
        if (saved != null) screen = Stage.Done(fromJson(saved), now())
        else if (again.isNotEmpty() && bootCount() != boots) work { it.afterReboot(again == "site", vpnOff) }
        else if (prefs.p.getBoolean("busy", false)) {
            note("Телефон закрыл приложение посреди работы")
            prefs.p.edit().putBoolean("busy", false).apply()
            screen = Stage.Done(Outcome(false, "Меня прервали", "Телефон закрыл приложение, пока я чинил. Один раз коротко коснись кнопки «Проверить ещё раз», и я начну заново.", "Нет интернета? Ворон не успел проверить."), now())
        }
        PayReminder.schedule(ctx)
    }

    /** wifi = интернет уже есть через мобильный, но просят оживить и домашний вайфай. */
    fun repair(wifi: Boolean = false) = work { it.run(wifi) }

    /** Интернет есть, не открывается что-то одно. */
    fun one() = work { it.one() }

    private fun work(job: (Doctor) -> Outcome) {
        val id = ++run
        answers.clear(); consents.clear(); askedAt = 0; waitingIntent = null
        prefs.p.edit().remove("result").putBoolean("busy", true).commit()
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        note("$START ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.VERSION.INCREMENTAL}, ${pi.versionName}")
        thread(name = "crow") {
            val o = try {
                job(Doctor(phone!!, Hands(id), payment))
            } catch (_: Stopped) {
                return@thread
            } catch (e: Exception) {
                note("Ошибка: ${e.javaClass.simpleName}: ${e.message}")
                Outcome(false, "Не получилось", "Я споткнулся на ровном месте. Попробуй ещё раз.", "Интернет не работает, ворон не смог разобраться.")
            }
            ui.post {
                if (id != run) return@post
                note("Итог: ${o.title}. ${o.body.replace("\n\n", " ")}")
                prefs.p.edit().putString("result", toJson(o)).putBoolean("busy", false).commit()
                show(Stage.Done(o, now()))
            }
        }
    }

    /** Пока висел итог, интернет вернулся. */
    fun cameBack(was: Stage.Done) {
        if (screen !== was) return
        val o = Outcome(
            true, if (was.o.needWifi) "Готово! Вайфай работает" else "Готово! Интернет работает", "Интернет вернулся, можно пользоваться.",
        )
        note("Вернулся, пока показывали итог")
        prefs.p.edit().putString("result", toJson(o)).commit()
        show(Stage.Done(o, now()))
    }

    fun answer(a: Act) { if (screen is Stage.Asking) answers.offer(a) }

    fun home() {
        if (screen !is Stage.Done && screen !is Stage.Home) note("Остановили на полпути")
        run++
        prefs.p.edit().remove("result").remove("reboot").putBoolean("busy", false).apply()
        show(Stage.Home(now()))
    }

    /** Вопрос, на который не ответили полчаса, уже никому не нужен. */
    fun dropStale() { if (screen is Stage.Asking && now() - screen.at > 30 * 60_000) home() }

    fun consentAnswer(ok: Boolean) { consents.offer(ok) }

    /** internal ради снимков экранов в тестах. */
    internal fun show(v: Stage) { screen = v; page = 0; onChange?.invoke() }

    /** Телефон может и не пустить, тогда человек вернётся сам, как написано на экране. */
    private fun comeBack() {
        if (awaySince == 0L || onChange != null || now() - awaySince > 3 * 60_000) return
        awaySince = 0
        try {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Exception) { }
    }

    private class Hands(private val id: Int) : Face {
        private fun alive() { if (id != run) throw Stopped() }

        override fun work(pic: Pic, title: String, body: String, ms: Long) {
            alive()
            val at = now()
            ui.post { if (id == run) show(Stage.Work(pic, title, body, at + ms, at)) }
        }

        override fun ask(q: Question, done: () -> Boolean): Act {
            alive()
            answers.clear()
            ui.post { if (id == run) show(Stage.Asking(q, now())) }
            while (true) {
                alive()
                val a = answers.poll(300, TimeUnit.MILLISECONDS) ?: if (done()) Act.AUTO else continue
                note("${q.title}: ${when (a) { Act.YES -> q.yes; Act.NO -> q.no; Act.THIRD -> q.third; Act.AUTO -> "вижу сам, что сделано" }}")
                if (a == Act.AUTO) ui.post { if (id == run) comeBack() }
                return a
            }
        }

        override fun consent(): Consent {
            alive()
            // Сам вызов prepare может сразу отключить чужой VPN, сюда попадаем только после «Да».
            val ask = try { VpnService.prepare(ctx) } catch (e: Exception) {
                note("Запрос VPN: ошибка ${e.javaClass.simpleName}")
                return Consent.REFUSED_BY_PHONE
            } ?: return Consent.YES
            consents.clear()
            ui.post {
                val f = askSystem
                if (f == null) waitingIntent = ask else { askedAt = now(); f(ask) }
            }
            while (true) {
                alive()
                val ok = consents.poll(300, TimeUnit.MILLISECONDS) ?: continue
                val took = now() - askedAt
                askedAt = 0
                // отказ быстрее, чем человек успел бы прочитать: вопроса не было, стоит «Постоянная VPN»
                return if (ok) Consent.YES else if (took < 700) Consent.REFUSED_BY_PHONE else Consent.NO
            }
        }

        override fun now() = Engine.now()
        override fun sleep(ms: Long) { alive(); Thread.sleep(ms); alive() }
        override fun note(s: String) = Engine.note(s)
        override fun beforeReboot(what: String, vpnOff: Boolean) {
            alive()
            prefs.p.edit().putString("reboot", what).putBoolean("reboot_vpn", vpnOff).putInt("boots", bootCount()).commit()
        }
    }

    /** Сколько раз телефон включали: так отличаем перезагрузку от простого закрытия приложения. */
    private fun bootCount() = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun now() = SystemClock.elapsedRealtime()

    fun note(s: String) {
        val all = synchronized(log) {
            log += "${System.currentTimeMillis()}|$s"
            tidy()
            JSONArray(log).toString()
        }
        prefs.p.edit().putString("log", all).apply()
    }

    /** Старое убирается само: храним 30 дней и не больше 50 последних проверок. */
    private fun tidy() {
        val old = System.currentTimeMillis() - 30 * 86_400_000L
        log.removeAll { it.substringBefore('|').toLong() < old }
        val starts = log.indices.filter { START in log[it] }
        if (starts.size > 50) log.subList(0, starts[starts.size - 50]).clear()
        while (log.size > 800) log.removeAt(0)
    }

    /** Записи уходят в публичный чат, поэтому имён, телефонов, договора и сроков оплаты в них нет. */
    fun report(): String {
        val day = SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT)
        var all = synchronized(log) { log.joinToString("\n") { day.format(Date(it.substringBefore('|').toLong())) + " " + it.substringAfter('|') } }
        for (x in listOf(prefs.helper, prefs.helperPhone, prefs.ispPhone, prefs.contract)) if (x.length > 1) all = all.replace(x, "***")
        all = all.replace(Regex("(надо было|срок был) \\d+ [а-я]+"), "$1 ***").replace(Regex("\\+?\\d[\\d ()-]{8,}\\d"), "***")
        return all.ifEmpty { "Пока пусто: ворон ещё ничего не чинил." }
    }

    private fun toJson(o: Outcome) = JSONObject().put("ok", o.ok).put("title", o.title).put("body", o.body)
        .put("sms", o.sms).put("helper", o.helper).put("isp", o.isp).put("tell", o.tell).put("wifi", o.wifi).put("needWifi", o.needWifi).put("one", o.one).put("say", o.say).put("still", o.still).toString()

    private fun fromJson(s: String) = JSONObject(s).let {
        Outcome(it.getBoolean("ok"), it.getString("title"), it.getString("body"), it.getString("sms"), it.getBoolean("helper"), it.getBoolean("isp"), it.optBoolean("tell"), it.optBoolean("wifi"), it.optBoolean("needWifi"), it.optBoolean("one"), it.optString("say"), it.optBoolean("still"))
    }
}
