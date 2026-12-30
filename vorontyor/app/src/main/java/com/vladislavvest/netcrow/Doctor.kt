package com.vladislavvest.netcrow

/** Картинка сверху: поза ворона или показ шторки по кругу. */
enum class Pic { HELLO, SEARCH, FIX, WAIT, JOY, SAD, ASK, CALL, LIGHT, BOX, LAMP, CABLE, UNPLUG, PLUG, BILL, SHADE_WIFI, SHADE_PLANE, SHADE_MOBILE }

/** AUTO нажимает не человек: ворон сам увидел, что нужное сделано. */
enum class Act { YES, NO, THIRD, AUTO }

enum class Open { CLOCK, AIRPLANE, WIFI, WIFI_LIST, VPN, DNS, PORTAL, MOBILE }

enum class Ask { CLOCK, ONE_KIND, ONE_AFTER_VPN, ONE_APP, ONE_SITE, ONE_REBOOT, ONE_AFTER_REBOOT, PLANE, WIFI_ON, VPN, VPN_BY_HAND, DNS, PORTAL, AT_HOME, LIGHT, RED_LAMP, CABLES, PLUG, ROUTER, RED_AGAIN, PICK_WIFI, MONEY, MOBILE }

/** Одно действие на один экран. next = надпись на кнопке, которая ведёт к следующему. */
data class Tip(val text: String, val pic: Pic? = null, val next: String = "Готово, дальше")

data class Question(
    val id: Ask,
    val pic: Pic,
    val title: String,
    val body: String,
    val yes: String? = null,
    val no: String? = null,
    val third: String? = null,
    /** Кнопка, которая открывает нужное окно телефона и сама на вопрос не отвечает. */
    val open: Pair<String, Open>? = null,
    /** Если не пусто, показываем по одному, а ответы только под последним. */
    val steps: List<Tip> = emptyList(),
    /** Запасной путь: его видит тот, кто коснулся «Не получается». */
    val help: String? = null,
    /** «Да» видно под каждым шагом: дальше можно и не идти. */
    val early: Boolean = false,
) {
    /** Всё, что может увидеть человек, для проверки слов. */
    val words get() = (listOf(title, body, yes, no, third, open?.first, help) + steps.flatMap { listOf(it.text, it.next) }).filterNotNull()
}

/** @param helper можно ли предложить позвать помощника; sms влезает в одну СМС, это 70 букв. */
data class Outcome(
    val ok: Boolean,
    val title: String,
    val body: String,
    val sms: String = "",
    val helper: Boolean = !ok,
    /** Похоже на провайдера: предложить ему позвонить. */
    val isp: Boolean = false,
    /** Интернет есть, но помощнику стоит знать: лёг VPN, он может поднять сервер. */
    val tell: Boolean = false,
    /** Интернет идёт через мобильный, можно предложить починить вайфай. */
    val wifi: Boolean = false,
    /** Мобильный работает, ждём именно вайфай: сами по себе сайты ничего не доказывают. */
    val needWifi: Boolean = false,
    /** Интернет в порядке, предложить разобраться с одним сайтом или программой. */
    val one: Boolean = false,
    /** Что сказать провайдеру по телефону. */
    val say: String = "",
    /** Что-то одно так и не открылось: не радуемся и Яндекс не предлагаем. */
    val still: Boolean = false,
)

/** Оплата домашнего интернета. Мобильный оплачивается отдельно, сюда не относится. */
interface Bill {
    /** Когда надо было заплатить («10 декабря»), если срок прошёл и «Оплатили» не нажато. Иначе null. */
    fun overdue(): String?
    fun paid()
}

/** Через это ворон разговаривает с человеком. */
interface Face {
    fun work(pic: Pic, title: String, body: String, ms: Long)
    fun ask(q: Question, done: () -> Boolean): Act
    fun consent(): Consent
    fun now(): Long
    fun sleep(ms: Long)
    fun note(s: String)
    /** Запомнить, на чём остановились: после перезагрузки телефона продолжим. Пустое what = забыть. */
    fun beforeReboot(what: String, vpnOff: Boolean) {}
}

/**
 * Порядок починки, от простого к сложному. Каждая починка один раз.
 * Как только интернет заработал, дальше ворон не лезет.
 * Сначала то, что ворон может сам, потом вопросы человеку, роутер почти в конце.
 */
class Doctor(private val phone: Phone, private val face: Face, private val bill: Bill) {
    private val notes = ArrayList<String>()
    private var wifiTouched = false
    private var vpnAsked = false
    private var vpnKept = false
    private var noLight = false
    private var home = false
    private var dark = false
    private var red = false
    private var routerDone = false
    private var notPaid: String? = null
    private var portalAsked = false
    private var portalStays = false
    private var planeStays = false
    private var clockStays = false
    private var signalSeen = false
    /** Мобильный работает, чиним только вайфай: открывшиеся сайты сами по себе ничего не доказывают. */
    private var wifiOnly = false

    fun run(wifi: Boolean = false): Outcome {
        wifiOnly = wifi
        val s = phone.look()
        face.work(
            Pic.SEARCH, if (wifi) "Смотрю, что с вайфаем…" else "Смотрю, что сломалось…",
            if (s.onMobile) "Сейчас интернет идёт через мобильный. ${s.wifiWords}" else "Это недолго, я быстро.", 9_000,
        )
        signalSeen = s.mobileConnected
        face.note(
            "Вижу: вайфай ${if (!s.wifiOn) "выключен" else if (s.wifiConnected) "подключён" else "включён, не подключён"}, " +
                "VPN ${onOff(s.vpn)}, мобильный ${onOff(s.mobileData)}${if (s.mobileConnected) " и подключён" else ""}" +
                (if (s.airplane) ", режим полёта" else "") + (if (s.roaming) ", роуминг" else "") + (if (s.sim) "" else ", нет сим-карты"),
        )
        if (wifiOnly) {
            face.sleep(2_500) // успеть прочитать
            return wifiOn() ?: portal() ?: wifiRestart() ?: portal() ?: atHome() ?: failed()
        }
        val c = check(3_000)
        if (c.link == Link.FULL && c.slow && s.vpn) {
            vpn(slow = true)?.let { return it }
            return working()
        }
        if (c.link == Link.FULL) return working()
        if (c.link == Link.LIMITED && !s.vpn && !phone.look().ownDns) return limited()

        return plane() ?: clock() ?: vpnFirst() ?: wifiOn() ?: vpn() ?: portal() ?: wifiRestart() ?: dns() ?: portal() ?: atHome() ?: mobile() ?: failed()
    }

    /**
     * Интернет есть, а что-то одно не открывается. Делаем всё сразу, от простого к долгому, и после каждого шага спрашиваем, помогло ли.
     * Ждать «до завтра» не советуем: причину мы не знаем, а пробовать можно сейчас.
     */
    fun one(): Outcome {
        face.work(Pic.SEARCH, "Проверяю интернет…", "Это недолго, я быстро.", 9_000)
        val c = check(3_000)
        if (c.link == Link.NONE) return run()
        if (c.link == Link.LIMITED && !phone.look().vpn) return limited()
        val site = face.ask(
            Question(
                Ask.ONE_KIND, Pic.ASK, "Что не открывается?", "Остальной интернет работает, я проверил. $TOUCH нужной кнопки.",
                yes = "Программа", third = "Сайт", no = "Назад",
            ),
        ) { false }.also { if (it == Act.NO) return working() } == Act.THIRD

        if (phone.look().vpn && oneVpn()) {
            did += VPN_OFF
            if (opened(Ask.ONE_AFTER_VPN, site, "VPN выключен", "")) return fine("Мешал VPN, я его выключил. $NO_VPN")
        }
        did += "Открывали заново."
        if (again(site)) return fine("Нужно было просто открыть заново.")
        val a = face.ask(
            Question(
                Ask.ONE_REBOOT, Pic.FIX, "Перезагрузим телефон", "", no = "Не хочу",
                steps = listOf(
                    Tip("Это быстро и часто помогает. Фотографии и сообщения никуда не денутся.\n\nПосле перезагрузки открой меня снова, я всё помню и продолжу.", next = "Понятно, дальше"),
                    Tip("Найди боковую кнопку, которой гасишь экран. Держи её, пока не появится слово «Перезагрузка» или «Перезапуск». Потом $touch этого слова.\n\nТелефон погаснет и через минуту или две включится сам."),
                ),
            ).also { face.beforeReboot(if (site) "site" else "app", VPN_OFF in did) },
        ) { false }
        face.beforeReboot("", false)
        return if (a == Act.YES) fine("") else sorry(site)
    }

    /** Телефон перезагрузили по нашей просьбе и открыли ворона снова. */
    fun afterReboot(site: Boolean, vpnOff: Boolean): Outcome {
        if (vpnOff && !phone.look().vpn) did += VPN_OFF
        did += "Телефон перезагрузили."
        face.work(Pic.SEARCH, "С возвращением!", "Смотрю, есть ли интернет.", 30_000)
        waitFor(20_000) { phone.look().anyNetwork }
        if (check(12_000).link == Link.NONE) return run()
        return if (opened(Ask.ONE_AFTER_REBOOT, site, "С возвращением!", "Телефон перезагрузился, интернет есть. ")) fine("Помогла перезагрузка.") else sorry(site)
    }

    private fun oneVpn(): Boolean {
        vpnAsked = true
        val a = face.ask(
            Question(
                Ask.VPN, Pic.ASK, "Можно выключить VPN?",
                "Некоторые сайты и программы не открываются, пока он включён. $NO_FEAR\n\n$VPN_WINDOW",
                yes = "Да, выключи", no = "Нет, оставь",
            ),
        ) { !phone.look().vpn }
        if (a == Act.NO) return false
        if (a == Act.YES && !dropVpn(phone.look().vpnId)) vpnByHand("Сам я его выключить не смог.")
        return !phone.look().vpn
    }

    private fun opened(id: Ask, site: Boolean, title: String, before: String) = face.ask(
        Question(
            id, Pic.ASK, title,
            before + (if (site) "Открой сайт, который не работал." else "Открой программу, которая не работала.") + " Потом вернись ко мне и скажи: получилось?",
            yes = "Да, открылось!", no = "Не открывается",
        ),
    ) { false } == Act.YES

    private fun again(site: Boolean) = face.ask(
        if (site) Question(
            Ask.ONE_SITE, Pic.FIX, "Загрузим сайт заново", "", yes = "Да, открылось!", no = "Не открывается", early = true,
            steps = listOf(
                Tip("Открой страницу, которая не работает. Поставь палец на середину экрана, проведи вниз и отпусти. Страница загрузится заново.\n\nПотом вернись ко мне. Открылось?", next = "Нет, дальше"),
                Tip("Посмотри на адрес сайта в строчке наверху: одна лишняя буква, и сайт уже другой. Поправь, если нужно. Открылось?"),
            ),
        ) else Question(
            Ask.ONE_APP, Pic.FIX, "Закроем и откроем", "", yes = "Да, открылось!", no = "Не открывается",
            steps = listOf(
                Tip(
                    "Прочитай до конца, потом делай:\n\n1. Внизу экрана найди квадратик или три чёрточки. $TOUCH этого значка. Появятся картинки открытых программ.\n" +
                        "2. Найди нужную картинку и смахни её пальцем вбок или вверх. Она исчезнет.\n3. Вернись ко мне.",
                ),
                Tip("Теперь открой ту программу снова: найди её значок и $touch. Подожди полминуты и вернись ко мне. Открылось?"),
            ),
            help = "Значит, на твоём телефоне по-другому. Прочитай до конца, потом делай:\n\n1. Поставь палец на самый низ экрана, туда, где тонкая полоска.\n" +
                "2. Веди палец вверх до середины экрана и немного подержи. Появятся картинки открытых программ.\n3. Найди нужную и смахни её пальцем вверх. Она исчезнет.\n4. Вернись ко мне и коснись «Вернуться назад».",
        ),
    ) { false } == Act.YES

    private fun fine(why: String) = Outcome(true, "Вот и славно!", "$why Ты молодец.".trim())

    /** Не утверждаем, что сайт сломан: знаем только, что телефон и связь ни при чём. */
    private fun sorry(site: Boolean) = Outcome(
        true, "Телефон в порядке",
        "И интернет тоже. Похоже, дело в ${if (site) "самом сайте" else "самой программе"}, и починят это без тебя. Попробуй открыть попозже.",
        fit("Интернет есть, ${if (site) "сайт" else "программа"} не открывается.", emptyList()), helper = false, tell = true, still = true,
    )

    /** Что уже сделано, для сообщения помощнику. Только то, что правда было. */
    private val did = LinkedHashSet<String>()

    /** Одна СМС это 70 букв: сначала беда, потом сделанное и что осталось, сколько влезет целыми фразами. */
    private fun fit(what: String, left: List<String>): String {
        val order = listOf("Роутер перезагрузили.", "Телефон перезагрузили.", VPN_OFF, "Шнуры проверили.", "Розетку проверили.", "Вайфай перезапустили.", "Открывали заново.")
        val more = order.filter { it in did && (it != VPN_OFF || !phone.look().vpn) }
        var all = what
        // если место есть только на одно, важнее, что осталось сделать
        for (x in left + more) if (all.length + 1 + x.length <= 70) all += " $x"
        return all
    }

    // ---------- шаги ----------

    /** С чужой датой сайты не открываются: телефон считает их пропуска просроченными. */
    private fun clock(): Outcome? {
        if (!phone.findClock()) return null
        face.note("На телефоне сбиты дата и время")
        val today = phone.today()
        val a = face.ask(
            Question(
                Ask.CLOCK, Pic.ASK, "Сбились дата и время",
                "Из-за этого сайты не открываются. Прочитай до конца, потом делай:\n\n" +
                    "1. $TOUCH большой кнопки ниже. Откроются настройки времени.\n" +
                    "2. Найди строчку «Автоматически», «Время сети» или похожую. Справа от неё ползунок.\n" +
                    "3. Если ползунок серый, $touch его, и он станет цветным. Если он уже цветной, коснись его, подожди немного и коснись ещё раз.",
                no = "Не получается", open = "Открыть время" to Open.CLOCK,
                help = "Поставим вручную. ${if (today.isEmpty()) "Посмотри сегодняшнее число на календаре." else "Сейчас на самом деле $today."}\n\n" +
                    "1. $TOUCH большой кнопки ниже.\n" +
                    "2. Ползунок у слова «Автоматически» сделай серым.\n" +
                    "3. Коснись строчки «Дата», выбери нужное число и год, коснись «ОК». Так же поправь время.",
            ),
        ) { !phone.clockWrong() }
        if (a != Act.AUTO) {
            clockStays = true
            return failed()
        }
        face.work(Pic.WAIT, "Время верное!", "Проверяю интернет.", 14_000)
        return after("Сбились дата и время.")
    }

    private fun plane(): Outcome? {
        if (!phone.look().airplane) return null
        val a = face.ask(
            Question(
                Ask.PLANE, Pic.SHADE_PLANE, "Включён режим полёта",
                "Из-за него телефон ни с чем не связан. Выключим его:\n\n$SHADE\n3. Найди там самолётик, сейчас он яркий. $TOUCH его. Самолётик станет серым, и я сразу это увижу.",
                no = "Не получается", open = "Открыть настройки" to Open.AIRPLANE,
                help = "1. $TOUCH большой кнопки ниже. Откроются настройки телефона.\n" +
                    "2. Найди строчку «Режим полёта» или «Авиарежим». Справа от неё цветной ползунок.\n" +
                    "3. $TOUCH ползунка. Он станет серым.",
            ),
        ) { !phone.look().airplane }
        if (a != Act.AUTO) {
            planeStays = true
            return failed()
        }
        face.work(Pic.WAIT, "Отлично!", "Жду, когда телефон найдёт сеть.", 25_000)
        waitFor(20_000) { phone.look().anyNetwork }
        return after("Был включён режим полёта.")
    }

    private fun wifiOn(): Outcome? {
        if (phone.look().wifiOn) return null
        face.work(Pic.FIX, "Включаю вайфай…", "Если появится окошко с вопросом, $touch слова «Разрешить».", 8_000)
        wifiTouched = true
        if (!switchWifi(true)) {
            val a = face.ask(
                Question(
                    Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай",
                    "Телефон не даёт мне самому, поможешь?\n\n$WIFI_SHADE",
                    no = "Не получается", open = "Открыть вайфай" to Open.WIFI, help = WIFI_HELP,
                ),
            ) { phone.look().wifiOn }
            if (a != Act.AUTO) return null
        }
        face.work(Pic.WAIT, "Вайфай включён!", "Жду, когда он подключится.", 25_000)
        if (!waitFor(20_000) { phone.look().wifiConnected }) {
            face.note("Вайфай к сети не подключился")
            return null
        }
        return after("Был выключен вайфай.")
    }

    /** Самый частый случай: интернет есть, а сервер VPN лёг. Тогда с него и начинаем, остальное трогать незачем. */
    private fun vpnFirst(): Outcome? {
        if (!phone.look().vpnToBlame) return null
        vpn()?.let { return it }
        return if (vpnKept && phone.look().vpnToBlame) failed() else null
    }

    private fun vpn(slow: Boolean = false): Outcome? {
        val s = phone.look()
        // без самой сети толку от отключения VPN нет, вернёмся к нему, когда сеть появится
        if (vpnAsked || !s.vpn || !s.anyNetwork) return null
        vpnAsked = true
        val a = face.ask(
            Question(
                Ask.VPN, Pic.ASK, if (s.vpnToBlame && !slow) "Интернет есть, сломался VPN" else "Можно выключить VPN?",
                (if (slow) "Через него интернет идёт очень медленно. " else if (s.vpnToBlame) "Похоже, VPN не отвечает и никуда не пускает. Выключить его? "
                else "Похоже, он мешает интернету. ") +
                    "$NO_FEAR\n\n$VPN_WINDOW",
                yes = "Да, выключи", no = "Нет, оставь",
            ),
        ) { !phone.look().vpn }
        if (a == Act.NO) {
            vpnKept = true
            face.note("VPN трогать не разрешили")
            return null
        }
        if (a == Act.YES && !dropVpn(s.vpnId) && !vpnByHand("Сам я его выключить не смог.")) {
            vpnKept = true
            return null
        }
        face.work(Pic.WAIT, "VPN выключен", "Смотрю, заработал ли интернет.", 14_000)
        val c = check(10_000)
        if (phone.look().vpn) {
            face.note("VPN включился снова сам")
            if (!vpnByHand("Я его выключил, но он включается снова.")) {
                vpnKept = true
                return null
            }
            return vpnResult(check(12_000), slow)
        }
        return vpnResult(c, slow)
    }

    /** Виноват VPN или нет, видно только после отключения. */
    private fun vpnResult(c: Check, slow: Boolean): Outcome? {
        if (c.link == Link.NONE) {
            notes += "VPN я выключил. $NO_VPN"
            did += VPN_OFF
            return null
        }
        val what = if (slow) "VPN работал слишком медленно, я его выключил." else "Сломался VPN, я его выключил."
        val sms = if (slow) "VPN работал очень медленно, отключили. Обычный интернет есть." else "VPN не отвечает, отключили. Обычный интернет есть."
        if (c.link == Link.LIMITED) return limited().let { it.copy(body = "$what $NO_VPN\n\n${it.body}") }
        return Outcome(
            true, "Обычный интернет работает", (listOf("$what $NO_VPN") + notes).joinToString("\n\n"),
            sms, helper = false, tell = true,
        )
    }

    private fun dropVpn(id: String): Boolean {
        face.work(Pic.FIX, "Выключаю VPN…", VPN_WINDOW, 8_000)
        val c = face.consent()
        face.note("Разрешение на VPN: $c")
        if (c != Consent.YES) return false
        if (waitFor(5_000) { phone.look().vpnId != id }) return true
        val own = phone.ownVpn()
        face.note("Свой пустой VPN: $own")
        return waitFor(5_000) { phone.look().vpnId != id }.also { if (!it) face.note("VPN не отключился") }
    }

    private fun vpnByHand(why: String): Boolean = face.ask(
        Question(
            Ask.VPN_BY_HAND, Pic.ASK, "Выключи VPN",
            "$why Прочитай до конца, потом делай:\n\n" +
                "1. $TOUCH большой кнопки ниже. Откроется список VPN.\n" +
                "2. Там будет название и цветной ползунок справа. $TOUCH ползунка, он станет серым.\n" +
                "3. Ползунка нет? Тогда коснись самого названия, а потом слова «Отключить».",
            no = "Не получается", open = "Открыть VPN" to Open.VPN,
            help = "Можно выключить и в самой программе VPN. Найди её значок среди других программ и открой. Обычно там одна большая круглая кнопка. $TOUCH её, и появится слово «Отключено». Потом вернись ко мне.",
        ),
    ) { !phone.look().vpn } == Act.AUTO

    private fun wifiRestart(): Outcome? {
        if (wifiTouched || !phone.look().wifiOn) return null
        wifiTouched = true
        face.work(Pic.FIX, "Перезапускаю вайфай…", "Иногда он просто зависает.", 25_000)
        if (switchWifi(false)) face.sleep(1_500) else face.note("Телефон не дал выключить вайфай")
        if (!switchWifi(true)) {
            // выключили сами, значит, обязаны включить обратно
            val a = face.ask(
                Question(
                    Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай",
                    WIFI_SHADE,
                    no = "Не получается", open = "Открыть вайфай" to Open.WIFI, help = WIFI_HELP,
                ),
            ) { phone.look().wifiOn }
            if (a != Act.AUTO) return null
        }
        did += "Вайфай перезапустили."
        if (!waitFor(20_000) { phone.look().wifiConnected }) return null
        return after("Вайфай завис, я его перезапустил.")
    }

    private fun dns(): Outcome? {
        val s = phone.look()
        if (!s.ownDns || !s.anyNetwork) return null
        val a = face.ask(
            Question(
                Ask.DNS, Pic.ASK, "Мешает личный DNS",
                "Это настройка телефона, из-за неё не открываются сайты. Прочитай до конца, потом делай:\n\n" +
                    "1. $TOUCH большой кнопки ниже. Откроются настройки связи.\n" +
                    "2. Найди строчку «Личный DNS» или «Частный DNS» и $touch её.\n" +
                    "3. В окошке коснись слова «Автоматически», потом «Сохранить».",
                no = "Не получается", open = "Открыть настройки" to Open.DNS,
                help = "Строчка бывает спрятана. $TOUCH большой кнопки ниже и проведи пальцем снизу вверх, чтобы увидеть конец списка. Если есть строчка «Дополнительно» или «Ещё», коснись её: «Личный DNS» там.",
            ),
        ) { !phone.look().ownDns }
        if (a != Act.AUTO) return null
        face.work(Pic.WAIT, "Готово!", "Проверяю интернет.", 10_000)
        return after("Мешал личный DNS в настройках.")
    }

    private fun portal(): Outcome? {
        if (portalAsked || !phone.look().portal) return null
        portalAsked = true
        val a = face.ask(
            Question(
                Ask.PORTAL, Pic.ASK, "Сеть просит оплатить или войти",
                "1. $TOUCH большой кнопки ниже. Откроется страница.\n" +
                    "2. Прочитай, что там написано. В кафе или поликлинике найди слово «Войти» или «Подключиться» и $touch его. Дома это обычно просьба оплатить интернет.\n" +
                    "3. Потом вернись ко мне.\n\nНомер карты не вписывай, сначала позвони другу.",
                no = "Не помогло", open = "Открыть страницу" to Open.PORTAL,
            ),
        ) { phone.look().let { !it.portal && it.wifiChecked } }
        if (a != Act.AUTO) {
            portalStays = true
            return null
        }
        face.work(Pic.WAIT, "Отлично!", "Проверяю интернет.", 10_000)
        return after("Сеть просила оплатить или войти.")
    }

    /**
     * Дальше нужны руки человека, и только если он дома, у своей коробочки.
     * Порядок утверждён автором: свет, красная лампочка и шнуры, перезагрузка, оплата, и только потом звонок провайдеру.
     * Для мамы роутер здесь «коробочка с рожками», медиаконвертер «коробочка с лампочками».
     */
    private fun atHome(): Outcome? {
        if (!phone.look().wifiOn) return null
        val a = face.ask(
            Question(Ask.AT_HOME, Pic.BOX, "Мы сейчас дома?", "Дома стоит коробочка с рожками, от неё идёт вайфай. Получится к ней подойти?", yes = "Да", no = "Нет"),
        ) { alive() }
        if (a == Act.AUTO) return after("Вайфай ожил сам.")
        if (a == Act.NO) return null
        home = true

        // вайфай ловится, значит, роутер под током и про свет спрашивать незачем
        if (!phone.look().wifiConnected) {
            val light = face.ask(
                Question(Ask.LIGHT, Pic.LIGHT, "Свет дома есть?", "Подойди к выключателю на стене и щёлкни им. Лампа загорелась?", yes = "Да, горит", no = "Нет, темно"),
            ) { phone.look().wifiConnected }
            if (light == Act.NO) {
                noLight = true
                return null
            }
        } else face.note("Роутер ${when (phone.router()) { true -> "отвечает"; false -> "не отвечает"; null -> "не понять" }}")

        lamp()?.let { return it }
        if (dark) return null
        router()?.let { return it }
        pickWifi()?.let { return it }
        money()
        return null
    }

    /** Проверить шнуры быстрее, чем перезагружать. */
    private fun lamp(): Outcome? {
        val a = face.ask(
            Question(
                Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?",
                "Подойди к коробочке с рожками и посмотри на её маленькие лампочки. Зелёные, синие и белые это хорошо. Мы ищем красную.\n\nЕсли рядом стоит вторая коробочка с лампочками, посмотри и на неё.",
                yes = "Да, красная", no = "Нет", third = "Вообще ничего не горит",
            ),
        ) { alive() }
        if (a == Act.AUTO) return after("Вайфай ожил сам.")
        if (a == Act.NO) return null
        if (a == Act.YES) {
            red = true
            val c = face.ask(
                Question(
                    Ask.CABLES, Pic.CABLE, "Проверь шнуры",
                    "", yes = "Готово", no = "Не могу",
                    steps = listOf(
                        Tip("Подойди к коробочке, где горит красная лампочка. Посмотри, куда в неё воткнуты провода, обычно это сзади. Ничего пока не выдёргивай.", next = "Вижу провода, дальше"),
                        Tip("Возьми толстый провод за его кончик у самой коробочки. Мягко надави внутрь, пока не щёлкнет или не упрётся. Так же проверь остальные толстые провода."),
                        Tip("Может быть ещё один провод, совсем тонкий, как леска. Он хрупкий. Не дёргай его и не сгибай, только посмотри, не выпал ли он."),
                    ),
                ),
            ) { alive() }
            if (c == Act.NO) return null
            did += "Шнуры проверили."
            face.work(Pic.WAIT, "Спасибо!", "Смотрю, не ожил ли интернет.", 30_000)
            waitFor(20_000) { alive() }
            return after("Отошёл шнур.")?.also { red = false }
        }
        val p = face.ask(
            Question(
                Ask.PLUG, Pic.PLUG, "Проверь розетку",
                "", yes = "Загорелась!", no = "Не могу", early = true,
                steps = listOf(
                    Tip("От коробочки с рожками идёт провод к розетке. Найди вилку на его конце. Вынь её и воткни обратно, до самого конца. Подожди немного: лампочка загорелась?", next = "Не горит, дальше"),
                    Tip("Теперь посмотри, где этот же провод входит в саму коробочку. Там круглый кончик. Надави на него, чтобы вошёл до конца. Лампочка загорелась?", next = "Не горит, дальше"),
                    Tip("Иногда на коробочке сзади есть кнопка включения, размером с ноготь. Если она есть, надави на неё один раз. Совсем крошечную дырочку с кнопкой внутри не трогай! Лампочка загорелась?", next = "Не горит, дальше"),
                    Tip("Последнее. Воткни вилку в другую розетку, где точно есть ток, например где стоит лампа или чайник. Подожди минуту. Если не горит и там, коснись «Не могу», и я подскажу, что дальше."),
                ),
            ),
        ) { alive() }
        did += "Розетку проверили."
        if (p == Act.NO) {
            dark = true
            return null
        }
        boot()
        return after("Коробочка с рожками была без питания.")
    }

    private fun router(): Outcome? {
        val a = face.ask(
            Question(
                Ask.ROUTER, Pic.UNPLUG, "Выключим и включим",
                "", yes = "Готово, всё включено", no = "Не могу",
                steps = listOf(
                    Tip("Коробочка могла зависнуть. Дадим ей отдохнуть, это безопасно.\n\nПодойди к коробочке с рожками. Найди провод, который идёт от неё к розетке. На его конце вилка.", Pic.BOX, "Вижу вилку, дальше"),
                    Tip("Вынь эту вилку из розетки. Держись за вилку, а не за провод. Лампочки на коробочке погаснут. Остальные провода не трогай."),
                    Tip("Рядом есть вторая коробочка с лампочками? Вынь из розетки и её вилку. Если второй коробочки нет, просто иди дальше."),
                    Tip("Теперь медленно сосчитай вслух до десяти: один, два, три… Спешить не надо.", Pic.WAIT, "Десять! Дальше"),
                    Tip("Если вторая коробочка есть, сначала воткни обратно её вилку. Если нет, просто иди дальше.", Pic.PLUG),
                    Tip("Воткни обратно вилку от коробочки с рожками, до самого конца. На коробочке загорятся лампочки. Загорелись?", Pic.PLUG),
                ),
            ),
        ) { false }
        if (a != Act.YES) return null
        routerDone = true
        did += "Роутер перезагрузили."
        boot()
        after(REBOOT)?.let { return it }
        if (red) {
            red = face.ask(
                Question(Ask.RED_AGAIN, Pic.LAMP, "Красная лампочка ещё горит?", "Подойди к коробочке и посмотри ещё раз. Это важно для мастера.", yes = "Да, горит", no = "Нет"),
            ) { alive() } == Act.YES
            if (alive()) return after(REBOOT)
        }
        return null
    }

    private fun boot() {
        face.work(Pic.WAIT, "Коробочка просыпается…", "Это до трёх минут. Лампочки будут мигать, так и надо. Ничего не трогай, можно пока попить чаю.", 180_000)
        // сразу после «Готово» телефон ещё может показывать старую сеть
        face.sleep(10_000)
        waitFor(165_000) { phone.look().let { it.wifiConnected && (it.wifiChecked || it.vpn) } }
    }

    private fun pickWifi(): Outcome? {
        if (phone.look().wifiConnected) return null
        val a = face.ask(
            Question(
                Ask.PICK_WIFI, Pic.ASK, "Выбери свой вайфай",
                "Прочитай до конца, потом делай:\n\n" +
                    "1. $TOUCH большой кнопки ниже. Откроется список названий.\n" +
                    "2. Найди там своё. Оно написано на наклейке снизу коробочки с рожками, рядом со словом SSID или Wi-Fi.\n" +
                    "3. $TOUCH этого названия.\n" +
                    "4. Телефон спросит пароль? Он на той же наклейке, рядом со словом «Пароль», Password или Key.",
                no = "Не получается", open = "Открыть список" to Open.WIFI_LIST,
                help = "Пароль пиши точь-в-точь как на наклейке: большие буквы большими, маленькие маленькими.\n\n" +
                    "Названия нет в списке? Подойди ближе к коробочке и подожди минуту. Наклейки нет или пароль не подходит? Тогда коснись «Всё равно не получается», позовём помощь.",
            ),
        ) { phone.look().wifiConnected }
        if (a != Act.AUTO) return null
        face.work(Pic.WAIT, "Подключился!", "Проверяю интернет.", 12_000)
        return after("Телефон отключился от твоего вайфая.")
    }

    private fun money() {
        if (portalStays || !phone.look().wifiConnected) return
        val day = bill.overdue() ?: return
        val a = face.ask(
            Question(
                Ask.MONEY, Pic.BILL, "Интернет оплачен?",
                "Платить надо было $day. Найди последнюю квитанцию или спроси того, кто платит.",
                yes = "Уже оплатили", no = "Не оплачен",
            ),
        ) { false }
        if (a == Act.YES) bill.paid()
        if (a == Act.NO) notPaid = day
    }

    /** Через вайфай пошёл интернет. Под VPN отметке Android верить нельзя, она может быть старой. */
    private fun alive() = phone.look().let { it.wifiChecked && !it.vpn }

    private fun mobile(): Outcome? {
        val s = phone.look()
        if (!s.sim || s.airplane) return null
        if (s.roaming) {
            face.note("Роуминг: мобильный интернет не предлагаю, это дорого")
            return null
        }
        val atHome = if (home) failed() else null
        if (!s.mobileData) {
            val a = face.ask(
                Question(
                    Ask.MOBILE, Pic.SHADE_MOBILE, "Включи мобильный интернет",
                    "Вайфай пока не ожил, а мобильный может выручить. Он тратит гигабайты с телефона.\n\n$SHADE\n3. Найди там две стрелки, вверх и вниз. $TOUCH их. Значок станет ярким, и я сразу это увижу.",
                    no = "Не надо", open = "Открыть настройки" to Open.MOBILE,
                    help = "1. $TOUCH большой кнопки ниже. Откроется окошко или настройки.\n" +
                        "2. Найди строчку «Мобильный интернет» или «Передача данных». Справа от неё серый ползунок.\n" +
                        "3. $TOUCH ползунка. Он станет цветным.",
                ),
            ) { phone.look().mobileData }
            if (a != Act.AUTO) return null
        } else if (!s.wifiConnected) return null // он и так включён и уже не помог
        face.work(Pic.WAIT, "Пробую мобильный", "Проверяю, пойдёт ли интернет через него.", 25_000)
        waitFor(10_000) { phone.look().mobileConnected }
        var c = check(6_000)
        if (c.link == Link.NONE && phone.look().wifiConnected) {
            // телефон может держаться за вайфай без интернета
            if (switchWifi(false)) {
                waitFor(10_000) { phone.look().mobileConnected }
                c = check(8_000)
                if (c.link == Link.NONE) switchWifi(true)
                else notes += "Вайфай я пока выключил. Когда он оживёт, коснись кнопки «Починить», и я включу его снова."
            }
        }
        if (c.link == Link.NONE) return vpn()
        val o = result(c, "Интернет сейчас мобильный." + if (atHome == null) " Вайфай не работает." else "\n\nА вот дома: " + atHome.body.replaceFirstChar { it.lowercase() })
        return if (o == null) null else if (atHome == null) o.copy(needWifi = true) else o.copy(needWifi = true, sms = atHome.sms, helper = true, isp = atHome.isp, say = atHome.say)
    }

    // ---------- итоги ----------

    /** Что-то починили: проверяем, помогло ли. */
    private fun after(cause: String): Outcome? {
        val c = check(12_000)
        // сеть появилась, но мог мешать ещё и VPN, до которого раньше не дошли
        return result(c, cause) ?: vpn()
    }

    private fun result(c: Check, cause: String): Outcome? = when (c.link) {
        Link.FULL -> Outcome(true, "Готово! Интернет работает", (listOf(cause) + notes).joinToString("\n\n"))
        Link.LIMITED -> if (phone.look().vpn && !vpnAsked) null else limited()
        Link.NONE -> null
    }

    private fun working(): Outcome {
        val s = phone.look()
        val mobile = !s.vpn && s.mobileConnected && !s.wifiChecked
        return Outcome(
            true, "Интернет работает!",
            if (mobile) "Он идёт через мобильный. ${s.wifiWords} Если ты дома, могу починить и вайфай."
            else "Сайты открываются. А если не открывается что-то одно, коснись кнопки ниже, разберёмся.",
            "", helper = false, wifi = mobile, needWifi = mobile, one = true,
        )
    }

    private fun limited(): Outcome {
        val mobile = !phone.look().wifiConnected
        return Outcome(
            false, "Телефон исправен",
            (listOf(
                if (mobile) "Часть сайтов открывается, а часть нет. Похоже, мобильный интернет сейчас ограничили. Ничего не трогай, а если рядом есть вайфай, подключись к нему."
                else "Часть сайтов открывается, а часть нет. Похоже, дело в самих сайтах или в провайдере. Ничего не трогай.",
            ) + notes).joinToString("\n\n"),
            fit("Интернет работает не весь: часть сайтов не открывается.", emptyList()),
        )
    }

    private fun failed(): Outcome {
        val s = phone.look()
        // звонок провайдеру только после перезагрузки: он первым делом о ней и спросит
        val isp = home && routerDone && (s.wifiConnected || red)
        val (body, sms) = when {
            planeStays -> "Включён режим полёта, без него никак." to "Нет интернета: не могу выключить режим полёта."
            clockStays -> "На телефоне сбиты дата и время, поэтому сайты не открываются." to "Нет интернета: на телефоне сбиты дата и время."
            wifiOnly && !home -> "Вайфай здесь не ожил, но интернет идёт через мобильный. Будешь дома, попробуем ещё раз." to "Вайфай не работает, сижу через мобильный."
            noLight -> "Дома нет света, поэтому молчит и вайфай. Дадут свет, и он вернётся сам." to "Нет интернета: дома нет света."
            dark -> "Коробочка с рожками не включается: ни одна лампочка не горит. Похоже, сломалась она или её шнур." to "Нет интернета: роутер не включается."
            notPaid != null -> "Похоже, интернет отключили за неуплату: платить надо было $notPaid." to "Нет интернета. Похоже, не оплачен, срок был $notPaid."
            red && routerDone -> "Выключили и включили, но красная лампочка горит. Похоже, авария у провайдера или повреждён провод." to "Нет интернета, горит красная лампочка."
            portalStays && s.wifiConnected -> "Сеть показывает свою страницу вместо интернета. Похоже, просит оплатить или войти." to "Нет интернета: сеть просит оплатить или войти."
            vpnKept && s.vpnToBlame -> "Похоже, интернет есть, а сломался VPN. Но он остался включённым, поэтому ничего не открывается." to "Не работает VPN, а выключить не вышло."
            vpnKept && s.vpn -> "Возможно, мешает VPN, но он остался включённым." to "Нет интернета, включён VPN. Может, из-за него."
            routerDone && s.wifiConnected -> "Выключили и включили, не помогло. Похоже, авария у провайдера." to "Вайфай есть, интернета нет."
            routerDone -> "Выключили и включили, но вайфай так и не появился." to "Нет интернета, вайфай пропал."
            s.wifiConnected -> "Вайфай есть, а интернета в нём нет." to "Вайфай есть, интернета нет."
            s.mobileData && (s.mobileConnected || signalSeen) ->
                "Мобильный интернет включён, но не идёт. Связь слабая, её ограничили или кончились деньги на счёте." to "Мобильный интернет включён, но не работает."
            else -> "Телефон не нашёл ни вайфая, ни мобильного интернета." to "Нет интернета: ни вайфая, ни мобильного."
        }
        val words = if (!isp) "" else if (notPaid != null) "Интернета нет. Проверьте, пожалуйста, оплату" else "Интернета нет, роутер перезагружали${if (red) ", горит красная лампочка" else ""}"
        val tell = if (!isp || notPaid != null) emptyList() else listOf("Провайдеру скажи так: «$words».")
        val left = when {
            isp && notPaid == null -> listOf("Надо звонить провайдеру.")
            home && !routerDone && !noLight && !dark -> listOf("Роутер не трогали.")
            else -> emptyList()
        }
        return Outcome(false, "Сам не справился", (listOf(body) + tell + notes).joinToString("\n\n"), fit(sms, left), isp = isp, needWifi = wifiOnly, say = words)
    }

    // ---------- мелочи ----------

    /** Сразу после смены сети сайты часто ещё не открываются, поэтому пробуем, пока не выйдет время. */
    private fun check(ms: Long): Check {
        val end = face.now() + ms
        fun look() = phone.sites().let { if (wifiOnly && !phone.look().wifiChecked) Check(Link.NONE) else it }
        var best = look()
        while (best.link != Link.FULL && face.now() < end) {
            face.sleep(1_000)
            val c = look()
            if (c.link < best.link || c.link == Link.FULL) best = c
        }
        face.note("Сайты: ${words(best)}")
        return best
    }

    private fun words(c: Check) = when (c.link) {
        Link.FULL -> if (c.slow) "открываются, но очень медленно" else "открываются"
        Link.LIMITED -> "открываются только российские"
        Link.NONE -> "не открываются"
    } + if (c.why.isEmpty()) "" else " (${c.why})"

    private fun switchWifi(on: Boolean): Boolean {
        val accepted = phone.setWifi(on)
        val done = waitFor(if (accepted) 25_000 else 3_000) { phone.look().wifiOn == on }
        face.note("Вайфай ${if (on) "включить" else "выключить"}: телефон ${if (accepted) "принял" else "отказал"}, ${if (done) "вышло" else "не вышло"}")
        return done
    }

    private fun waitFor(ms: Long, ready: () -> Boolean): Boolean {
        val end = face.now() + ms
        while (true) {
            if (ready()) return true
            if (face.now() >= end) return false
            face.sleep(200)
        }
    }

    private fun onOff(b: Boolean) = if (b) "включён" else "выключен"

    private companion object {
        /** Как именно трогать экран, одними и теми же словами везде. */
        const val TOUCH = "Один раз коротко коснись"
        const val touch = "один раз коротко коснись"
        const val SHADE = "1. Поставь палец на самый верх экрана, туда, где часы.\n2. Не отрывая палец, проведи вниз. Выедет шторка со значками."
        const val WIFI_SHADE = "$SHADE\n3. Найди там значок вайфая, это три дужки веером. $TOUCH его. Значок станет ярким, и я сразу это увижу."
        const val WIFI_HELP = "1. $TOUCH большой кнопки ниже. Откроется вайфай.\n" +
            "2. Наверху будет слово Wi-Fi, а справа от него серый ползунок.\n" +
            "3. $TOUCH ползунка. Он станет цветным."
        const val NO_FEAR = "Фотографии и сообщения никуда не денутся."
        const val VPN_WINDOW = "Если появится окошко про подключение, не пугайся, это я прошу. $TOUCH слова «ОК»."
        const val VPN_OFF = "VPN выключили."
        const val REBOOT = "Всё зависло, но мы выключили и включили, и помогло."
        const val NO_VPN = "То, что открывалось через него, пока не откроется."
    }
}
