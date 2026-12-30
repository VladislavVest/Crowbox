package com.vladislavvest.voronproba

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

enum class Act { START, SKIP, WIFI, VPN_YES, VPN_NO, COPY }

/** Проверка идёт по порядку, ворон сам переходит дальше, когда видит, что нужное сделано. */
enum class Stage { HOME, WIFI_OFF, WIFI_FIX, VPN_ON, VPN_ASK, DONE }

data class Screen(
    val pose: String,
    val title: String,
    val body: String,
    val acts: List<Pair<String, Act>> = emptyList(),
    val work: Boolean = false,
    /** Когда примерно закончим, по часам Android. 0 = не показывать. */
    val until: Long = 0,
    val since: Long = 0,
)

/**
 * Вся работа ворона. Живёт отдельно от окна: окно можно закрыть, повернуть или потерять,
 * а проверка дойдёт до конца, и итог будет ждать человека. Итог переживает и выгрузку приложения.
 */
@SuppressLint("StaticFieldLeak") // хранит только applicationContext
object Crow {
    private lateinit var ctx: Context
    lateinit var phone: Phone
        private set
    private val ui = Handler(Looper.getMainLooper())
    private val prefs get() = ctx.getSharedPreferences("crow", Context.MODE_PRIVATE)
    private val log = ArrayList<String>()

    var stage = Stage.HOME
        private set
    var screen = Screen("hello", "", "")
        private set
    var seen: Seen? = null
        private set
    var net: Net? = null
        private set
    var onChange: (() -> Unit)? = null

    val working get() = screen.work
    /** Ждём ответа из окна Android «Запрос на подключение». */
    var asking = false
        private set

    private var checkingNet = false
    private var netAt = 0L
    private var wifiSaid = ""
    private var vpnSaid = ""
    private var askedAt = 0L
    private var vpnBase = ""
    /** Что ворон делает прямо сейчас, по шагам, для экрана. */
    private val trail = ArrayList<String>()
    private var before: Net? = null

    private const val YES = "получилось! Я "

    /** В тестах меньше 1, чтобы не ждать по-настоящему. */
    var pace = 1.0

    fun start(c: Context) {
        if (::ctx.isInitialized) return
        ctx = c.applicationContext
        phone = Phone(ctx)
        prefs.getString("log", null)?.let { a -> JSONArray(a).let { j -> for (i in 0 until j.length()) log += j.getString(i) } }
        val ver = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        note("Запуск: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.VERSION.INCREMENTAL}, $ver")
        restore()
    }

    /** Только для тестов: как будто приложение выгрузили и открыли снова. */
    fun restart(c: Context, forget: Boolean) {
        ctx = c.applicationContext
        phone = Phone(ctx)
        if (forget) prefs.edit().clear().commit()
        asking = false; seen = null; net = null; checkingNet = false; before = null; log.clear(); trail.clear()
        wifiSaid = ""; vpnSaid = ""; vpnBase = ""
        restore()
    }

    private fun restore() {
        wifiSaid = prefs.getString("wifi", "")!!
        vpnSaid = prefs.getString("vpn", "")!!
        when (val was = Stage.valueOf(prefs.getString("stage", null) ?: Stage.HOME.name)) {
            Stage.WIFI_FIX, Stage.VPN_ASK -> if (prefs.getBoolean("job", false)) {
                note("Телефон закрыл приложение посреди работы")
                val s = phone.look()
                if (was == Stage.WIFI_FIX) wifiDone("меня прервали, телефон закрыл приложение. Сейчас вайфай ${onOff(s.wifiOn)}.")
                else vpnDone("меня прервали, телефон закрыл приложение. Сейчас VPN ${onOff(s.vpn)}.")
            } else enter(was)
            else -> enter(was)
        }
    }

    // ---------- порядок проверки ----------

    fun press(act: Act, activity: MainActivity) {
        if (working) return
        when (act) {
            Act.START -> {
                wifiSaid = ""; vpnSaid = ""
                note("--- Новая проверка ---")
                enter(Stage.WIFI_OFF)
            }
            Act.WIFI -> fixWifi()
            Act.VPN_YES -> takeVpn(activity)
            Act.VPN_NO -> vpnDone("ты не разрешил отключать, не проверял.")
            Act.SKIP -> if (stage == Stage.VPN_ON) vpnDone("пропустили, не проверял.") else wifiDone("пропустили, не проверял.")
            Act.COPY -> activity.copyReport()
        }
    }

    private fun enter(next: Stage) {
        val s = phone.look()
        stage = when {
            next == Stage.WIFI_OFF && !s.wifiOn -> Stage.WIFI_FIX
            next == Stage.VPN_ON && s.vpn -> Stage.VPN_ASK
            else -> next
        }
        prefs.edit().putString("stage", stage.name).putString("wifi", wifiSaid).putString("vpn", vpnSaid).putBoolean("job", false).commit()
        val skip = "Пропустить" to Act.SKIP
        go(
            when (stage) {
                Stage.HOME -> Screen("hello", "Привет! Проверим?", "Я сам поведу по шагам, их четыре. Просто делай, что написано.", listOf("Начать" to Act.START))
                Stage.WIFI_OFF -> Screen("ask", "Выключи вайфай", "Шаг 1 из 4\nПроведи пальцем с самого верха экрана вниз и нажми на значок вайфая. Дальше я сам.", listOf(skip))
                Stage.WIFI_FIX -> Screen("hello", "Теперь я его включу", "Шаг 2 из 4\nЕсли телефон спросит, нажми «Разрешить».", listOf("Включи вайфай" to Act.WIFI, skip))
                Stage.VPN_ON -> Screen("ask", "Включи свой VPN", "Шаг 3 из 4\nОткрой свой VPN, включи его и вернись сюда. Дальше я сам.", listOf(skip))
                Stage.VPN_ASK -> Screen("ask", "Можно выключить VPN?", "Шаг 4 из 4\nТелефон может спросить про «запрос на подключение». Это я, нажми «ОК».", listOf("Да" to Act.VPN_YES, "Нет" to Act.VPN_NO))
                Stage.DONE -> Screen(
                    if (wifiSaid.startsWith(YES) && vpnSaid.startsWith(YES)) "joy" else "sad", "Всё, проверил!",
                    "Вайфай: $wifiSaid\n\nVPN: $vpnSaid", listOf("Скопировать отчёт" to Act.COPY, "Проверить ещё раз" to Act.START),
                )
            },
        )
    }

    private fun wifiDone(said: String) = ui.post { wifiSaid = said; note("Итог по вайфаю: $said"); enter(Stage.VPN_ON) }.let {}
    private fun vpnDone(said: String) = ui.post { vpnSaid = said; note("Итог по VPN: $said"); enter(Stage.DONE) }.let {}

    // ---------- вайфай ----------

    private fun fixWifi() {
        val was = phone.look()
        begin("search", "Включаю вайфай…", "Если телефон спросит, нажми «Разрешить».", 10)
        work(::wifiDone) {
            if (was.airplane) note("Включён режим полёта")
            val accepted = try {
                phone.askWifiOn().also { note("Прошу телефон включить вайфай: ${if (it) "принял" else "отказал"}") }
            } catch (e: Exception) {
                note("Прошу телефон включить вайфай: ошибка ${e.javaClass.simpleName}: ${e.message}")
                false
            }
            // Приняли: даём время ответить на вопрос телефона. Отклонили: ждём чуть-чуть, вдруг вопрос запоздал.
            if (!waitFor(if (accepted) 30_000 else 6_000) { phone.look().wifiOn }) {
                note("Вайфай не включился")
                return@work if (was.airplane) "не включил, мешает режим полёта."
                else if (accepted) "не включил: телефон согласился, но вайфай так и не включился."
                else "не включил: телефон запретил."
            }
            note("Вайфай включился")
            step("wait", "Я включил вайфай!", "Жду, когда он подключится и пойдёт интернет.", 25)
            waitFor(20_000) { phone.look().wifiConnected }
            val s = phone.look()
            note(if (s.wifiConnected) "К сети подключился" else "К сети за 20 с не подключился")
            val n = if (s.wifiConnected) sitesOpen(15_000) else phone.internet()
            note(words(n))
            YES + when {
                !s.wifiConnected -> "включил его, но к сети телефон пока не подключился."
                n.any -> "включил его, интернет работает."
                else -> "включил его, но сайты не открываются."
            }
        }
    }

    // ---------- VPN ----------

    /** Сам вызов prepare может сразу отключить чужой VPN, поэтому он только после «Да». */
    private fun takeVpn(activity: MainActivity) {
        before = net
        vpnBase = phone.vpnId()
        begin("search", "Отключаю VPN…", "Если телефон спросит, нажми «ОК».", 0)
        note("До отключения: ${net?.let { words(it) } ?: "сайты не проверены"}")
        try {
            val ask = VpnService.prepare(ctx)
            if (ask == null) {
                note("Прошу место VPN: телефон дал сразу, без вопроса")
                dropVpn()
            } else {
                note("Прошу место VPN: телефон задаёт вопрос")
                asking = true
                askedAt = now()
                activity.askSystem(ask)
            }
        } catch (e: Exception) {
            asking = false
            note("Прошу место VPN: ошибка ${e.javaClass.simpleName}: ${e.message}")
            vpnDone("не отключил: телефон не показал свой вопрос.")
        }
    }

    fun answered(ok: Boolean) {
        // Приложение могли выгрузить, пока висел вопрос: ответ всё равно доводим до дела.
        val ms = if (askedAt > 0) now() - askedAt else -1
        asking = false
        askedAt = 0
        note("Ответ на вопрос: ${if (ok) "ОК" else "нет"}" + if (ms >= 0) ", через ${ms / 1000}.${ms % 1000 / 100} с" else "")
        when {
            ok -> dropVpn()
            ms in 0..700 -> vpnDone("не отключил: телефон отказал сам, не спросив. Скорее всего, у твоего VPN в настройках стоит «Постоянная VPN».")
            else -> vpnDone("не отключил: в вопросе телефона не нажали «ОК».")
        }
    }

    /** Окно вернулось, а ответа из вопроса Android нет: решаем по тому, что видно. */
    fun noAnswer() {
        if (!asking) return
        note("Ответ на вопрос телефона потерялся")
        answered(phone.vpnId() != vpnBase)
    }

    private fun dropVpn() {
        begin("search", "Отключаю VPN…", "Подожди немного.", 6)
        work(::vpnDone) {
            val base = vpnBase.ifEmpty { "?" }
            var start = now()
            var moved = waitFor(6_000) { phone.vpnId() != base }
            if (!moved) {
                note("Твой VPN ещё работает, включаю свой пустой")
                step("search", "Отключаю VPN…", "Пробую вторым способом.", 10)
                OwnVpn.result = null
                try {
                    ctx.startService(Intent(ctx, OwnVpn::class.java))
                    waitFor(8_000) { OwnVpn.result != null }
                } catch (e: Exception) {
                    OwnVpn.result = "ошибка ${e.javaClass.simpleName}: ${e.message}"
                }
                val own = OwnVpn.result ?: "не ответил"
                note("Свой пустой VPN: ${if (own == OwnVpn.OK) "включился и закрылся" else own}")
                start = now()
                moved = waitFor(6_000) { phone.vpnId() != base }
                if (!moved) {
                    note("Твой VPN не отключился")
                    return@work "не отключил: телефон разрешил, но VPN так и работает." +
                        if (own == OwnVpn.OK) "" else " Мой пустой VPN не включился."
                }
            }
            val off = now()
            if (phone.vpnId().isEmpty()) note("Твой VPN отключился через ${(off - start) / 1000} с")
            step("wait", "Я отключил VPN!", "Смотрю, не включится ли он снова и открываются ли сайты.", 20)
            val sites = AtomicReference<Net?>()
            val t = thread { sites.set(sitesOpen(16_000)) }
            val back = waitFor(12_000) { phone.vpnId().isNotEmpty() }
            val after = (now() - off) / 1000
            if (back) note("VPN включился снова сам через $after с") else note("За 12 с VPN не вернулся")
            t.join()
            val n = sites.get() ?: Net(false, false, "проверка сорвалась")
            note(words(n))
            if (back) "отключил, но он сам включился снова через $after с." else YES + "отключил его. " + verdict(n, phone.look())
        }
    }

    private fun verdict(n: Net, s: Seen): String {
        val was = before
        return when {
            n.any && was != null && !was.any -> "Сайты снова открываются, похоже, мешал он."
            n.any -> "Сайты открываются."
            !s.wifiOn && s.mobileData == true -> "Сайты всё равно не открываются: похоже, мобильный интернет слабый или его ограничили."
            else -> "Сайты всё равно не открываются, похоже, VPN ни при чём."
        }
    }

    // ---------- ход работы ----------

    private fun go(s: Screen) {
        screen = s.copy(since = now())
        onChange?.invoke()
    }

    private fun begin(pose: String, t: String, b: String, sec: Int) {
        prefs.edit().putBoolean("job", true).commit()
        if (!working) synchronized(log) { trail.clear() }
        go(working(pose, t, b, sec))
    }

    private fun step(pose: String, t: String, b: String, sec: Int) {
        ui.post { go(working(pose, t, b, sec)) }
    }

    private fun working(pose: String, t: String, b: String, sec: Int) =
        Screen(pose, t, b, work = true, until = if (sec == 0) 0 else now() + sec * 1000)

    /** Работа возвращает итог словами. Что бы ни случилось, итог будет. */
    private fun work(done: (String) -> Unit, job: () -> String) {
        thread {
            done(
                try {
                    job()
                } catch (e: Exception) {
                    note("Ошибка: ${e.javaClass.simpleName}: ${e.message}")
                    "не вышло, я споткнулся."
                },
            )
        }
    }

    private fun waitFor(ms: Long, ready: () -> Boolean): Boolean {
        val end = System.nanoTime() + (ms * 1_000_000 * pace).toLong()
        while (true) {
            if (ready()) return true
            if (System.nanoTime() > end) return false
            Thread.sleep((100 * pace).toLong().coerceAtLeast(5))
        }
    }

    /** Сразу после смены сети сайты часто ещё не открываются, поэтому пробуем, пока не выйдет время. */
    private fun sitesOpen(ms: Long): Net {
        var n = phone.internet()
        waitFor(ms) { if (!n.any) n = phone.internet(); n.any }
        return n
    }

    // ---------- что видит телефон ----------

    /** Зовётся раз в секунду, пока окно открыто. */
    fun refresh() {
        val s = phone.look()
        if (s != seen) {
            seen = s
            net = null
            if (!working) {
                if (stage == Stage.WIFI_OFF && !s.wifiOn) enter(Stage.WIFI_FIX)
                else if (stage == Stage.WIFI_FIX && s.wifiOn) enter(Stage.WIFI_OFF)
                else if (stage == Stage.VPN_ON && s.vpn) enter(Stage.VPN_ASK)
                else if (stage == Stage.VPN_ASK && !s.vpn) enter(Stage.VPN_ON)
            }
        }
        val old = now() - netAt > if (net?.any == true) 30_000 else 8_000
        if ((net == null || old) && !checkingNet && !working) {
            checkingNet = true
            thread {
                val n = phone.internet()
                ui.post {
                    checkingNet = false
                    netAt = now()
                    if (s == seen) net = n // пока проверяли, связь могла смениться
                    onChange?.invoke()
                }
            }
        }
        onChange?.invoke()
    }

    /** Подпись внизу экрана: заголовок и текст. */
    fun panel(): Pair<String, String> {
        val s = seen
        return when {
            working -> "Что я сделал" to synchronized(log) { trail.joinToString("\n") { "• $it" } }
            s == null -> "Сейчас" to ""
            stage == Stage.WIFI_OFF || stage == Stage.WIFI_FIX -> "Сейчас" to "Вайфай ${onOff(s.wifiOn)}"
            stage == Stage.VPN_ON || stage == Stage.VPN_ASK ->
                "Сейчас" to (if (wifiSaid.isEmpty()) "" else "Вайфай: $wifiSaid\n") + "VPN ${onOff(s.vpn)}"
            else -> "Что видит телефон" to lines()
        }
    }

    private fun lines(): String {
        val s = seen ?: return ""
        val n = net
        return listOfNotNull(
            "Вайфай: " + when {
                !s.wifiOn -> "выключен"
                !s.wifiConnected -> "включён, но не подключён"
                else -> "включён и подключён"
            },
            "VPN: " + onOff(s.vpn),
            "Мобильный интернет: " + (s.mobileData?.let { onOff(it) } ?: "не видно"),
            if (s.airplane) "Режим полёта: включён" else null,
            "Яндекс: " + opens(n?.yandex),
            "Википедия: " + opens(n?.wikipedia),
        ).joinToString("\n")
    }

    fun report(): String = synchronized(log) { log.joinToString("\n") } + "\n\nСейчас:\n" + lines() +
        (if (seen?.wifiConnected == false) "\nМобильная сеть: ${if (seen?.mobileConnected == true) "подключена" else "не подключена"}" else "") +
        net?.why?.takeIf { it.isNotEmpty() }?.let { "\nПочему не открылось: $it" }.orEmpty()

    private fun opens(b: Boolean?) = when (b) { null -> "проверяю…"; true -> "открывается"; false -> "не открывается" }
    private fun onOff(b: Boolean) = if (b) "включён" else "выключен"
    private fun words(n: Net) = "Яндекс ${opens(n.yandex)}, Википедия ${opens(n.wikipedia)}" +
        (if (n.why.isEmpty()) "" else " (${n.why})")

    private fun clock(t: Long) = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(t))
    fun now() = android.os.SystemClock.elapsedRealtime()

    private fun note(s: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) + " " + s
        val all = synchronized(log) {
            log += line
            trail += s
            while (log.size > 80) log.removeAt(0)
            JSONArray(log).toString()
        }
        prefs.edit().putString("log", all).apply()
    }
}
