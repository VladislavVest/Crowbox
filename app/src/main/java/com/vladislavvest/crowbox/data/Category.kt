package com.vladislavvest.crowbox.data

enum class Category(val title: String, val emoji: String, val defaultAction: String) {
    MOVIES("Фильмы и сериалы", "🎬", "Посмотреть"),
    BOOKS("Книги", "📚", "Прочитать"),
    MUSIC("Музыка и подкасты", "🎧", "Послушать"),
    FOOD("Еда и места", "🍜", "Сходить или приготовить"),
    SHOPPING("Покупки", "🛍️", "Купить"),
    WORK("Работа и вакансии", "💼", "Откликнуться"),
    FINANCE("Финансы и реквизиты", "💳", "Оплатить или перевести"),
    USEFUL("Полезное", "💡", "Запомнить"),
    IDEAS("Идеи", "✨", "Попробовать"),
    FUN("Приколы", "😂", "Посмеяться и показать друзьям"),
    OTHER("Другое", "📦", "Разобрать");

    companion object {
        fun of(key: String?): Category =
            entries.firstOrNull { it.name.equals(key?.trim(), ignoreCase = true) } ?: OTHER
    }
}
