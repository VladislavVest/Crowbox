package com.vladislavvest.netcrow

import android.content.Intent
import android.net.VpnService
import kotlin.concurrent.thread

/**
 * Свой пустой VPN на секунду. Android держит только один VPN, поэтому чужой при этом отключается.
 * Маршрутов нет, так что через него ничего не идёт, и сразу после он закрывается сам.
 */
class OwnVpn : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        thread {
            result = try {
                val fd = Builder().setSession("Ворон чинит интернет").addAddress("10.111.222.1", 32).establish()
                if (fd == null) "телефон не дал включить свой VPN"
                else {
                    Thread.sleep(HOLD_MS)
                    fd.close()
                    OK
                }
            } catch (e: Exception) {
                "ошибка ${e.javaClass.simpleName}: ${e.message}"
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val OK = "ok"
        private const val HOLD_MS = 1500L
        /** null, пока работа не кончилась. */
        @Volatile var result: String? = null
    }
}
