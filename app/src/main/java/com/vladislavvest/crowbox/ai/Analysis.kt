package com.vladislavvest.crowbox.ai

/** Что удалось понять про скриншот. */
data class Analysis(
    /** Ключ категории (встроенной или своей). */
    val category: String,
    val title: String,
    val summary: String,
    val action: String,
    val details: String,
    val link: String,
    val source: String,
    /** Насколько правила уверены в категории (сумма признаков). */
    val confidence: Int = 0,
)
