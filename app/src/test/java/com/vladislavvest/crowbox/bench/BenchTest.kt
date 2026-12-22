package com.vladislavvest.crowbox.bench

import com.vladislavvest.crowbox.ai.RuleAnalyzer
import com.vladislavvest.crowbox.data.Cat
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.Ocr
import org.junit.Test
import java.io.File

/** Временный стенд: результаты чтения из /tmp/bench/out/<вариант>/ocr.json → название по правилам приложения. */
class BenchTest {
    private fun n(s: String) = s.lowercase().replace("×", "х").replace("x", "х").replace('ё', 'е').replace(Regex("[^a-zа-я0-9]+"), " ").trim()

    @Test fun run() {
        val root = File("/tmp/bench/out")
        if (!root.exists()) return
        val cats = Category.entries.map(Cat::from)
        val report = StringBuilder()
        root.listFiles()!!.filter { File(it, "ocr.txt").exists() }.sortedBy { it.name }.forEach { dir ->
            var ok = 0; var total = 0
            val rows = StringBuilder()
            File(dir, "ocr.txt").readLines().filter { it.isNotBlank() }.forEach { row ->
                val p = row.split('\t')
                val name = p[0]; val want = p[1].takeIf { it != "-" }
                val lines = ArrayList<String>(); val hs = ArrayList<Int>()
                val hl = ArrayList<String>(); val hh = ArrayList<Int>()
                p.drop(2).forEach { x -> if (x.startsWith("H")) { hh += x.drop(1).substringBefore('|').toInt(); hl += x.substringAfter('|') } else { hs += x.substringBefore('|').toInt(); lines += x.substringAfter('|') } }
                val heads = Ocr.pickHeadlines(hl, hh)
                val text = Ocr.clean(lines.joinToString("\n"))
                val a = RuleAnalyzer.analyze(text, cats, heads)
                val good = want != null && n(a.title) == n(want)
                if (want != null) { total++; if (good) ok++ }
                rows.append("${if (want == null) "  " else if (good) "✓ " else "✗ "}$name\t«${a.title}»\t(ждал «${want ?: "-"}»)\tсуть «${a.summary}»\t${a.category}\tзаг ${heads.take(3)}\n")
            }
            report.append("== ${dir.name}: названий верно $ok из $total\n").append(rows)
        }
        File("/tmp/bench/titles.txt").writeText(report.toString())
    }
}
