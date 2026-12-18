package com.vladislavvest.crowbox.ai

import com.vladislavvest.crowbox.data.Category

/** Что удалось понять про скриншот. */
data class Analysis(
    val category: Category,
    val title: String,
    val summary: String,
    val action: String,
    val details: String,
    val link: String,
    val source: String,
)
