package com.vladislavvest.netcrow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Все вопросы, какие задал Doctor: по ним проверяются экраны. */
internal val QUESTIONS: MutableMap<Ask, Question> by lazy { sortedMapOf<Ask, Question>().also { q -> collecting = q; DoctorTest().anyAnswersEndWell() } }
private var collecting: MutableMap<Ask, Question>? = null

/** Поддельный телефон с человеком: время идёт само, сайты открываются по правилу net. */
private class World(var s: Seen, var overdue: String? = null, var net: World.() -> Link) : Phone, Face, Bill {
    var t = 0L
    var slow = false
    var wifiAllowed = true
    var wifiJoins = true
    var consent = Consent.YES
    var vpnDrops = true
    var paid = false
    val asked = ArrayList<Ask>()
    val calls = ArrayList<String>()
    val human = HashMap<Ask, World.() -> Act>()
    private val later = ArrayList<Pair<Long, World.() -> Unit>>()

    fun on(a: Ask, f: World.() -> Act) = apply { human[a] = f }
    fun after(ms: Long, f: World.() -> Unit) { later += (t + ms) to f }
    private fun mom(x: String) = assertFalse("слово «роутер» на экране мамы: $x", x.replace(Regex("«Интернета нет.*?»"), "").contains("роутер", true))

    override fun look() = s
    override fun setWifi(on: Boolean): Boolean {
        calls += "wifi $on"
        if (!wifiAllowed) return false
        s = s.copy(wifiOn = on, wifiConnected = false, wifiChecked = false)
        if (on && wifiJoins) after(3_000) { s = s.copy(wifiConnected = s.wifiOn) }
        return true
    }
    override fun sites(): Check { sleep(1_000); return Check(net(), slow) }
    override fun router() = true
    var clockBad = false
    override fun findClock() = clockBad
    override fun clockWrong() = clockBad
    override fun today() = "30 декабря 2026 года, 17:00"
    override fun ownVpn(): String { calls += "own vpn"; return "ok" }
    override fun work(pic: Pic, title: String, body: String, ms: Long) { mom(title + body) }
    override fun ask(q: Question, done: () -> Boolean): Act {
        asked += q.id
        mom(q.words.joinToString(" "))
        for (x in q.words) assertFalse("«нажми» вместо «коротко коснись»: $x", x.contains("ажми"))
        if (q.steps.size > 1) assertTrue(q.steps.all { it.text.length < 330 })
        collecting?.putIfAbsent(q.id, q)
        val a = (human[q.id] ?: error("ворон спросил лишнее: ${q.id}")).invoke(this)
        if (a == Act.AUTO) assertTrue("${q.id}: условие не выполнено", done())
        if (a == Act.YES) assertTrue(q.yes != null)
        if (a == Act.NO) assertTrue(q.no != null)
        return a
    }
    override fun consent(): Consent {
        if (consent == Consent.YES && vpnDrops) s = s.copy(vpnId = "")
        return consent
    }
    override fun now() = t
    override fun sleep(ms: Long) {
        t += ms
        val due = later.filter { it.first <= t }
        later.removeAll(due)
        due.forEach { it.second(this) }
    }
    override fun note(s: String) {}
    var remembered = ""
    override fun beforeReboot(what: String, vpnOff: Boolean) { if (what.isNotEmpty()) remembered = what }
    override fun overdue() = overdue
    override fun paid() { paid = true; overdue = null }

    fun run(wifi: Boolean = false, one: Boolean = false): Outcome {
        val o = Doctor(this, this, this).let { if (one) it.one() else it.run(wifi) }
        mom(o.title + o.body)
        assertTrue("СМС длиннее 70: ${o.sms}", o.sms.length <= 70)
        if (!o.ok) assertTrue("нет текста СМС", o.sms.isNotEmpty())
        assertEquals("один вопрос дважды", asked.distinct(), asked)
        assertTrue("слишком долго: ${t / 1000} с", t < 480_000)
        return o
    }
}

class DoctorTest {
    private val home = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true)
    private val dead = home.copy(wifiChecked = false)
    private fun full(b: Boolean) = if (b) Link.FULL else Link.NONE

    @Test fun nothingBroken() {
        val w = World(home) { Link.FULL }
        val o = w.run()
        assertTrue(o.ok && o.one)
        assertTrue(w.asked.isEmpty() && w.calls.isEmpty())
    }

    /** Роутер выдернут, а телефон сам ушёл на мобильный: не прячем это, а предлагаем починить вайфай. */
    @Test fun mobileHidesDeadWifi() {
        fun w() = World(Seen(wifiOn = true, sim = true, mobileData = true, mobileConnected = true, mobileChecked = true)) { Link.FULL }
        assertTrue(w().run().let { it.ok && it.wifi && it.body.contains("через мобильный") })
        val fixed = w().on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }.on(Ask.RED_LAMP) { Act.THIRD }
            .on(Ask.PLUG) { s = s.copy(wifiConnected = true, wifiChecked = true); Act.AUTO }
        fixed.wifiJoins = false
        assertTrue(fixed.run(true).let { it.ok && it.body.contains("без питания") })
        val broken = w().on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.YES }
        val o = broken.run(true)
        assertTrue("сайты через мобильный не считаются", !o.ok && o.isp && o.body.contains("Провайдеру скажи так"))
        val out = w().on(Ask.AT_HOME) { Act.NO }
        out.wifiJoins = false
        assertTrue(out.run(true).body.contains("Будешь дома"))
    }

    @Test fun wifiWasOff() {
        val w = World(Seen()) { full(s.wifiConnected) }
        assertTrue(w.run().body.contains("Был выключен вайфай"))
        assertTrue(w.asked.isEmpty())
    }

    @Test fun phoneForbidsWifiSoHumanDoes() {
        val w = World(Seen()) { full(s.wifiConnected) }.on(Ask.WIFI_ON) { s = home; Act.AUTO }
        w.wifiAllowed = false
        assertTrue(w.run().ok)
    }

    @Test fun airplane() {
        val w = World(Seen(airplane = true, wifiOn = true)) { full(s.wifiConnected) }.on(Ask.PLANE) { s = home; Act.AUTO }
        assertTrue(w.run().body.contains("режим полёта"))
        val stays = World(Seen(airplane = true)) { Link.NONE }.on(Ask.PLANE) { Act.NO }
        assertFalse(stays.run().ok)
        assertEquals(listOf(Ask.PLANE), stays.asked)
    }

    /** Настоящий случай: вайфай выключен, мобильный включён, палочки есть, VPN не пускает. */
    @Test fun vpnOverMobile() {
        val w = World(Seen(sim = true, mobileData = true, mobileConnected = true, vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        w.wifiJoins = false
        val o = w.run()
        assertTrue(o.ok && o.tell && o.body.contains("Сломался VPN"))
        assertEquals(listOf(Ask.VPN), w.asked)
    }

    /** Мама звонит «не работает инет», а у VPN лёг сервер. */
    @Test fun vpnServerDied() {
        val w = World(home.copy(vpnId = "7", sim = true)) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        val o = w.run()
        assertTrue(o.ok && o.tell && o.title == "Обычный интернет работает" && o.body.contains("пока не откроется"))
        assertTrue("вайфай не трогаем", w.calls.none { it.startsWith("wifi") })
        val mobile = World(Seen(sim = true, mobileData = true, mobileConnected = true, mobileChecked = true, vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        assertTrue(mobile.run().tell && mobile.calls.isEmpty())
        val no = World(home.copy(vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.NO }
        val kept = no.run()
        assertTrue(!kept.ok && kept.body.contains("сломался VPN"))
        assertEquals(listOf(Ask.VPN), no.asked)
    }

    /** Отметка Android оказалась старой: VPN ни при чём, чиним дальше и не врём. */
    @Test fun vpnWasNotGuilty() {
        val w = World(home.copy(vpnId = "7")) { Link.NONE }.on(Ask.VPN) { s = s.copy(wifiChecked = false); Act.YES }.on(Ask.AT_HOME) { Act.NO }
        val o = w.run()
        assertTrue(!o.ok && !o.tell && o.body.contains("VPN я выключил") && !o.body.contains("Сломался"))
    }

    @Test fun vpnNotTouchedWithoutYes() {
        val w = World(dead.copy(vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.NO }.on(Ask.AT_HOME) { Act.NO }
        val o = w.run()
        assertTrue(w.s.vpn)
        assertTrue(o.body.contains("мешает VPN"))
        assertFalse("own vpn" in w.calls)
    }

    @Test fun vpnByHandWhenPhoneRefuses() {
        val w = World(dead.copy(vpnId = "7")) { full(!s.vpn) }
            .on(Ask.VPN) { Act.YES }.on(Ask.VPN_BY_HAND) { s = s.copy(vpnId = ""); Act.AUTO }
        w.consent = Consent.REFUSED_BY_PHONE
        assertTrue(w.run().ok)
    }

    @Test fun vpnComesBack() {
        val w = World(home.copy(vpnId = "7")) { full(!s.vpn) }
            .on(Ask.VPN) { after(300) { s = s.copy(vpnId = "8") }; Act.YES }
            .on(Ask.VPN_BY_HAND) { s = s.copy(vpnId = ""); Act.AUTO }
        assertTrue(w.run().ok)
        assertTrue(Ask.VPN_BY_HAND in w.asked)
    }

    @Test fun slowVpn() {
        val w = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { slow = false; Act.YES }
        w.slow = true
        assertTrue(w.run().body.contains("медленно"))
    }

    @Test fun wifiHung() {
        val w = World(dead) { full("wifi false" in calls && s.wifiConnected) }
        assertTrue(w.run().body.contains("завис"))
        assertTrue(w.asked.isEmpty())
        assertTrue(w.s.wifiOn)
    }

    @Test fun whiteList() {
        val w = World(Seen(sim = true, mobileData = true, mobileConnected = true)) { Link.LIMITED }
        val o = w.run()
        assertTrue(!o.ok && o.body.contains("ограничили") && o.title == "Телефон исправен")
        assertTrue(w.asked.isEmpty() && w.calls.isEmpty())
    }

    @Test fun noLightAtHome() {
        val w = World(Seen(wifiOn = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.NO }
        w.wifiJoins = false
        val o = w.run()
        assertTrue(o.body.contains("нет света"))
        assertFalse(o.isp)
    }

    private fun broken(red: Act, overdue: String? = null) = World(dead, overdue) { Link.NONE }
        .on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { red }.on(Ask.CABLES) { Act.YES }
        .on(Ask.ROUTER) { Act.YES }.on(Ask.RED_AGAIN) { Act.YES }.on(Ask.MONEY) { Act.NO }

    @Test fun approvedOrder() {
        val w = broken(Act.YES, "10 декабря")
        val o = w.run()
        assertEquals(listOf(Ask.AT_HOME, Ask.RED_LAMP, Ask.CABLES, Ask.ROUTER, Ask.RED_AGAIN, Ask.MONEY), w.asked)
        assertTrue(o.isp && o.body.contains("10 декабря"))
    }

    @Test fun redLampStays() {
        val o = broken(Act.YES).run()
        assertTrue(o.isp && o.body.contains("роутер перезагружали, горит красная лампочка"))
        assertEquals("Нет интернета, горит красная лампочка. Надо звонить провайдеру.", o.sms)
    }

    @Test fun paidSoItIsProvider() {
        val w = broken(Act.NO, "10 декабря").on(Ask.MONEY) { Act.YES }
        val o = w.run()
        assertTrue(w.paid && o.isp && o.body.contains("авария у провайдера"))
    }

    @Test fun noCallBeforeReboot() {
        val o = broken(Act.NO).on(Ask.ROUTER) { Act.NO }.run()
        assertFalse(o.isp)
    }

    @Test fun looseCable() {
        val w = broken(Act.YES).on(Ask.CABLES) { after(5_000) { s = home }; Act.YES }
        w.net = { full(s.wifiChecked) }
        assertTrue(w.run().body.contains("Отошёл шнур"))
        assertFalse(Ask.ROUTER in w.asked)
    }

    @Test fun nothingGlows() {
        val on = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.THIRD }.on(Ask.PLUG) { after(90_000) { s = home }; Act.YES }
        on.wifiJoins = false
        assertTrue(on.run().body.contains("без питания"))
        val off = World(Seen(wifiOn = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.THIRD }.on(Ask.PLUG) { Act.NO }
        off.wifiJoins = false
        val o = off.run()
        assertTrue(o.body.contains("не включается") && !o.isp)
    }

    @Test fun rebootHelps() {
        val w = broken(Act.NO).on(Ask.ROUTER) { s = Seen(wifiOn = true); after(100_000) { s = home }; Act.YES }
        w.net = { full(s.wifiChecked) }
        val o = w.run()
        assertTrue(o.ok && o.body.contains("выключили и включили"))
        assertTrue(w.t < 170_000)
    }

    @Test fun forgottenNetwork() {
        val w = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.YES }.on(Ask.PICK_WIFI) { s = home; Act.AUTO }
        w.wifiJoins = false
        assertTrue(w.run().ok)
    }

    @Test fun payPage() {
        val w = World(dead.copy(portal = true)) { full(s.wifiChecked) }.on(Ask.PORTAL) { s = home; Act.AUTO }
        w.wifiAllowed = false // чтобы перезапуск вайфая не сбросил страницу
        assertTrue(w.run().body.contains("оплатить или войти"))
    }

    @Test fun mobileHelpsWhileHomeIsBroken() {
        val w = broken(Act.YES).on(Ask.MOBILE) { s = s.copy(mobileData = true); Act.AUTO }
        w.s = w.s.copy(sim = true)
        w.net = { if (s.mobileData && !s.wifiOn) { s = s.copy(mobileConnected = true); Link.FULL } else Link.NONE }
        val o = w.run()
        assertTrue(o.ok && o.isp && o.body.contains("А вот дома"))
        assertFalse(w.s.wifiOn)
        assertTrue(o.body.contains("Вайфай я пока выключил"))
    }

    @Test fun wifiReturnedIfMobileIsNoGood() {
        val w = broken(Act.NO)
        w.s = w.s.copy(sim = true, mobileData = true)
        w.run()
        assertTrue(w.s.wifiOn)
    }

    @Test fun roamingIsNotOffered() {
        val w = World(Seen(wifiOn = true, sim = true, roaming = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.NO }
        w.wifiJoins = false
        w.run()
        assertFalse(Ask.MOBILE in w.asked)
    }

    @Test fun personalDns() {
        val w = World(dead.copy(ownDns = true)) { full(!s.ownDns) }.on(Ask.DNS) { s = s.copy(ownDns = false); Act.AUTO }
        assertTrue(w.run().body.contains("DNS"))
    }

    @Test fun wrongDate() {
        val w = World(home) { full(!clockBad) }.on(Ask.CLOCK) { clockBad = false; Act.AUTO }
        w.clockBad = true
        assertTrue(w.run().let { it.ok && it.body.contains("дата и время") })
        val no = World(home.copy(vpnId = "7")) { Link.NONE }.on(Ask.CLOCK) { Act.NO }
        no.clockBad = true
        assertTrue(no.run().let { !it.ok && it.body.contains("дата и время") && !it.isp })
    }

    @Test fun onlyOneThingIsBroken() {
        fun w() = World(home) { Link.FULL }
        assertTrue(w().run().one)
        assertTrue(w().on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_APP) { Act.YES }.run(one = true).let { it.ok && !it.tell })
        assertTrue(w().on(Ask.ONE_KIND) { Act.THIRD }.on(Ask.ONE_SITE) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }.run(one = true).let { it.tell && it.still && it.sms == "Интернет есть, сайт не открывается. Открывали заново." })
        val vpn = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.YES }.on(Ask.ONE_KIND) { Act.THIRD }
            .on(Ask.ONE_AFTER_VPN) { Act.NO }.on(Ask.ONE_SITE) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }
        assertTrue(vpn.run(one = true).sms.contains("VPN выключили")); assertFalse(vpn.s.vpn); assertEquals("site", vpn.remembered)
        val helped = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.YES }.on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_AFTER_VPN) { Act.YES }
        assertTrue(helped.run(one = true).body.contains("Мешал VPN"))
        val back = w().on(Ask.ONE_AFTER_REBOOT) { Act.NO }
        assertEquals("Интернет есть, сайт не открывается. Телефон перезагрузили.", Doctor(back, back, back).afterReboot(true, false).sms)
        val kept = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.NO }.on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_APP) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }
        assertFalse("чего не делали, о том не пишем", kept.run(one = true).sms.contains("VPN"))
        val off = World(Seen()) { full(s.wifiConnected) }
        assertTrue("интернета на деле нет: чиним", off.run(one = true).body.contains("вайфай"))
    }

    /** Любые ответы в любом сочетании: всегда есть итог, без повторов вопросов и лишних минут. */
    @Test fun anyAnswersEndWell() {
        val r = java.util.Random(7)
        repeat(20_000) {
            val b = { r.nextBoolean() }
            val on = b(); val con = on && b()
            val w = World(
                Seen(on, con, con && b(), con && b(), if (b()) "7" else "", r.nextInt(5) == 0, b(), r.nextInt(5) == 0, b(), b(), b(), r.nextInt(5) == 0),
                if (b()) "10 декабря" else null,
            ) { if (r.nextInt(12) == 0) Link.entries[r.nextInt(3)] else Link.NONE }
            w.wifiAllowed = b(); w.wifiJoins = b(); w.vpnDrops = b(); w.slow = b()
            w.consent = Consent.entries[r.nextInt(3)]; w.clockBad = r.nextInt(6) == 0
            val one = r.nextInt(5) == 0; if (one && b()) w.net = { Link.FULL }
            for (a in Ask.entries) w.on(a) {
                when (a) {
                    Ask.RED_LAMP, Ask.ONE_KIND -> listOf(Act.YES, Act.NO, Act.THIRD)[r.nextInt(3)]
                    Ask.CLOCK, Ask.PLANE, Ask.WIFI_ON, Ask.VPN_BY_HAND, Ask.DNS, Ask.PORTAL, Ask.PICK_WIFI, Ask.MOBILE -> if (b()) Act.NO else {
                        s = when (a) {
                            Ask.CLOCK -> { clockBad = false; s }
                            Ask.PLANE -> s.copy(airplane = false)
                            Ask.WIFI_ON -> s.copy(wifiOn = true)
                            Ask.VPN_BY_HAND -> s.copy(vpnId = "")
                            Ask.DNS -> s.copy(ownDns = false)
                            Ask.PORTAL -> s.copy(portal = false, wifiChecked = true)
                            Ask.PICK_WIFI -> s.copy(wifiConnected = true)
                            else -> s.copy(mobileData = true)
                        }
                        Act.AUTO
                    }
                    Ask.ONE_REBOOT -> Act.NO
                    else -> if (b()) Act.YES else Act.NO
                }
            }
            val before = w.s.wifiOn
            val o = try { if (one && r.nextInt(6) == 0) Doctor(w, w, w).afterReboot(b(), b()) else w.run(one = one) } catch (e: Throwable) { throw AssertionError("прогон $it, спросил ${w.asked}: ${e.message}", e) }
            if (o.isp) assertTrue(Ask.ROUTER in w.asked)
            // сами выключили вайфай и не вернули: только если мобильный от этого заработал
            if (before && !w.s.wifiOn && w.wifiAllowed) assertTrue(o.body.contains("Вайфай я пока выключил"))
        }
    }
}
