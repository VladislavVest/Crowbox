package com.vladislavvest.netcrow

/** Картинка сверху: поза ворона или показ шторки по кругу. */
enum class Pic { HELLO, SEARCH, FIX, WAIT, JOY, SAD, ASK, CALL, LIGHT, BOX, LAMP, CABLE, UNPLUG, PLUG, BILL, SHADE_WIFI, SHADE_PLANE, SHADE_MOBILE }

/** AUTO нажимает не человек: ворон сам увидел, что нужное сделано. */
enum class Act { YES, NO, THIRD, AUTO }

enum class Open { AIRPLANE, WIFI, WIFI_LIST, VPN, DNS, PORTAL, MOBILE }

enum class Ask { PLANE, WIFI_ON, VPN, VPN_BY_HAND, DNS, PORTAL, AT_HOME, LIGHT, RED_LAMP, CABLES, PLUG, ROUTER, RED_AGAIN, PICK_WIFI, MONEY, MOBILE }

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
)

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

        return plane() ?: vpnFirst() ?: wifiOn() ?: vpn() ?: portal() ?: wifiRestart() ?: dns() ?: portal() ?: atHome() ?: mobile() ?: failed()
    }

    // ---------- шаги ----------

    private fun plane(): Outcome? {
        if (!phone.look().airplane) return null
        val a = face.ask(
            Question(
                Ask.PLANE, Pic.SHADE_PLANE, "Включён режим полёта",
                "Из-за него нет связи. Проведи пальцем с самого верха экрана вниз и нажми на самолётик, как на картинке.",
                no = "Не получается", open = "Открыть настройки" to Open.AIRPLANE,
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
        face.work(Pic.FIX, "Включаю вайфай…", "Если телефон спросит, нажми «Разрешить».", 8_000)
        wifiTouched = true
        if (!switchWifi(true)) {
            val a = face.ask(
                Question(
                    Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай",
                    "Телефон не даёт мне самому. Проведи пальцем с самого верха экрана вниз и нажми на значок вайфая.",
                    no = "Не получается", open = "Открыть вайфай" to Open.WIFI,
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
                    "Если телефон спросит про подключение, нажми «ОК».",
                yes = "Да", no = "Нет",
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
        face.work(Pic.FIX, "Выключаю VPN…", "Если телефон спросит, нажми «ОК».", 8_000)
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
            "$why Нажми кнопку, потом выключи переключатель рядом с VPN.",
            no = "Не получается", open = "Открыть VPN" to Open.VPN,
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
                    "Проведи пальцем с самого верха экрана вниз и нажми на значок вайфая.",
                    no = "Не получается", open = "Открыть вайфай" to Open.WIFI,
                ),
            ) { phone.look().wifiOn }
            if (a != Act.AUTO) return null
        }
        if (!waitFor(20_000) { phone.look().wifiConnected }) return null
        return after("Вайфай завис, я его перезапустил.")
    }

    private fun dns(): Outcome? {
        val s = phone.look()
        if (!s.ownDns || !s.anyNetwork) return null
        val a = face.ask(
            Question(
                Ask.DNS, Pic.ASK, "Мешает личный DNS",
                "Нажми кнопку, найди «Личный DNS» и выбери «Автоматически» или «Выключено».",
                no = "Не получается", open = "Открыть настройки" to Open.DNS,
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
                "Дома это обычно страница провайдера, в кафе страница входа. Нажми кнопку и посмотри, что там написано.",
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
     * Порядок утвердил vlad: свет, красная лампочка и шнуры, перезагрузка, оплата, и только потом звонок провайдеру.
     * Для мамы роутер здесь «коробочка с рожками», медиаконвертер «коробочка с лампочками».
     */
    private fun atHome(): Outcome? {
        if (!phone.look().wifiOn) return null
        val a = face.ask(
            Question(Ask.AT_HOME, Pic.BOX, "Мы сейчас дома?", "Рядом с коробочкой с рожками, от которой идёт вайфай.", yes = "Да", no = "Нет"),
        ) { alive() }
        if (a == Act.AUTO) return after("Вайфай ожил сам.")
        if (a == Act.NO) return null
        home = true

        // вайфай ловится, значит, роутер под током и про свет спрашивать незачем
        if (!phone.look().wifiConnected) {
            val light = face.ask(
                Question(Ask.LIGHT, Pic.LIGHT, "Свет дома есть?", "Без света вайфай не работает.", yes = "Да", no = "Нет"),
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
                "Посмотри на коробочку с рожками. И на вторую коробочку с лампочками, если она есть.",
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
                    "Все ли вставлены до конца? Тонкий провод не дёргай и не перегибай, он хрупкий.",
                    yes = "Готово", no = "Не могу",
                ),
            ) { alive() }
            if (c == Act.NO) return null
            face.work(Pic.WAIT, "Спасибо!", "Смотрю, не ожил ли интернет.", 30_000)
            waitFor(20_000) { alive() }
            return after("Отошёл шнур.")?.also { red = false }
        }
        val p = face.ask(
            Question(
                Ask.PLUG, Pic.PLUG, "Проверь розетку",
                "Воткнут ли шнур коробочки с рожками в розетку и в неё саму? Можно попробовать другую розетку.",
                yes = "Загорелась!", no = "Так и не горит",
            ),
        ) { alive() }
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
                "Выдерни из розетки коробочку с рожками. И вторую, с лампочками, если она есть. Сосчитай до десяти. " +
                    "Включи сначала ту, что с лампочками, потом с рожками.",
                yes = "Готово", no = "Не могу",
            ),
        ) { false }
        if (a != Act.YES) return null
        routerDone = true
        boot()
        after(REBOOT)?.let { return it }
        if (red) {
            red = face.ask(
                Question(Ask.RED_AGAIN, Pic.LAMP, "Красная лампочка ещё горит?", "Посмотри ещё раз, это важно для мастера.", yes = "Да", no = "Нет"),
            ) { alive() } == Act.YES
            if (alive()) return after(REBOOT)
        }
        return null
    }

    private fun boot() {
        face.work(Pic.WAIT, "Коробочка просыпается…", "Это до трёх минут. Можно пока попить чаю.", 180_000)
        // сразу после «Готово» телефон ещё может показывать старую сеть
        face.sleep(10_000)
        waitFor(165_000) { phone.look().let { it.wifiConnected && (it.wifiChecked || it.vpn) } }
    }

    private fun pickWifi(): Outcome? {
        if (phone.look().wifiConnected) return null
        val a = face.ask(
            Question(
                Ask.PICK_WIFI, Pic.ASK, "Выбери свой вайфай",
                "Нажми кнопку и найди в списке название своей сети. Нажми на него и вернись сюда.",
                no = "Его там нет", open = "Открыть список" to Open.WIFI_LIST,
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
                "Платить надо было $day. Похоже, дело может быть в оплате.",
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
                    "Вайфай пока не ожил. Проведи пальцем с самого верха экрана вниз и нажми на две стрелки.",
                    no = "Не надо", open = "Открыть настройки" to Open.MOBILE,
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
                else notes += "Вайфай я пока выключил. Когда он оживёт, нажми «Починить» или включи вайфай."
            }
        }
        if (c.link == Link.NONE) return vpn()
        val o = result(c, "Интернет сейчас мобильный." + if (atHome == null) " Вайфай не работает." else "\n\nА вот дома: " + atHome.body.replaceFirstChar { it.lowercase() })
        return if (o == null) null else if (atHome == null) o.copy(needWifi = true) else o.copy(needWifi = true, sms = atHome.sms, helper = true, isp = atHome.isp)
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
            else "Сайты открываются. Если не открывается что-то одно, дело в нём самом, телефон ни при чём.",
            "Интернет есть, но что-то не открывается. Позвони мне.", helper = true, wifi = mobile, needWifi = mobile,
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
            "Интернет работает не весь: часть сайтов не открывается.",
        )
    }

    private fun failed(): Outcome {
        val s = phone.look()
        // звонок провайдеру только после перезагрузки: он первым делом о ней и спросит
        val isp = home && routerDone && (s.wifiConnected || red)
        val (body, sms) = when {
            planeStays -> "Включён режим полёта, без него никак." to "Нет интернета. Не могу выключить режим полёта."
            wifiOnly && !home -> "Вайфай здесь не ожил, но интернет идёт через мобильный. Будешь дома, попробуем ещё раз." to "Вайфай не работает, пока сижу через мобильный интернет."
            noLight -> "Дома нет света, поэтому молчит и вайфай. Дадут свет, и он вернётся сам." to "Нет интернета. Дома нет света."
            dark -> "Коробочка с рожками не включается: ни одна лампочка не горит. Похоже, сломалась она или её шнур." to "Нет интернета. Роутер не включается, лампочки не горят."
            notPaid != null -> "Похоже, интернет отключили за неуплату: платить надо было $notPaid." to "Нет интернета. Похоже, не оплачен, срок был $notPaid."
            red && routerDone -> "Выключили и включили, но красная лампочка горит. Похоже, авария у провайдера или повреждён провод." to "Нет интернета. Роутер перезагружали, горит красная лампочка."
            portalStays && s.wifiConnected -> "Сеть показывает свою страницу вместо интернета. Похоже, просит оплатить или войти." to "Нет интернета. Сеть просит оплатить или войти."
            vpnKept && s.vpnToBlame -> "Похоже, интернет есть, а сломался VPN. Но он остался включённым, поэтому ничего не открывается." to "VPN не отвечает, но остался включённым. Интернет, похоже, есть."
            vpnKept && s.vpn -> "Возможно, мешает VPN, но он остался включённым." to "Нет интернета. Возможно, мешает VPN, он включён."
            routerDone && s.wifiConnected -> "Выключили и включили, не помогло. Похоже, авария у провайдера." to "Нет интернета. Вайфай есть, роутер перезагружали."
            routerDone -> "Выключили и включили, но вайфай так и не появился." to "Нет интернета. Роутер перезагружали, вайфая всё равно нет."
            s.wifiConnected -> "Вайфай есть, а интернета в нём нет." to "Нет интернета. Вайфай подключён, но не работает."
            s.mobileData && (s.mobileConnected || signalSeen) ->
                "Мобильный интернет включён, но не идёт. Связь слабая, её ограничили или кончились деньги на счёте." to "Нет интернета. Мобильный включён, но не работает."
            else -> "Телефон не нашёл ни вайфая, ни мобильного интернета." to "Нет интернета: ни вайфая, ни мобильного."
        }
        val tell = if (!isp || notPaid != null) emptyList() else listOf(
            "Провайдеру скажи так: «Интернета нет, роутер перезагружали${if (red) ", горит красная лампочка" else ""}».",
        )
        return Outcome(false, "Сам не справился", (listOf(body) + tell + notes).joinToString("\n\n"), sms, isp = isp, needWifi = wifiOnly)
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
        const val REBOOT = "Всё зависло, но мы выключили и включили, и помогло."
        const val NO_VPN = "То, что открывалось через него, пока не откроется."
    }
}
