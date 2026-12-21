package com.vladislavvest.crowbox.data

enum class Category(val title: String, val emoji: String, val defaultAction: String, val enTitle: String) {
    MOVIES("Фильмы и сериалы", "🎬", "Посмотреть", "Movies & TV"),
    BOOKS("Книги", "📚", "Прочитать", "Books"),
    MUSIC("Музыка и подкасты", "🎧", "Послушать", "Music & podcasts"),
    GAMES("Игры", "🎮", "Поиграть", "Games"),
    FOOD("Еда и места", "🍜", "Сходить или приготовить", "Food & places"),
    SHOPPING("Покупки", "🛍️", "Купить", "Shopping"),
    WORK("Работа и вакансии", "💼", "Откликнуться", "Work & jobs"),
    FINANCE("Финансы и реквизиты", "💳", "Оплатить или перевести", "Money & bank details"),
    USEFUL("Полезное", "💡", "Запомнить", "Useful"),
    IDEAS("Идеи", "✨", "Попробовать", "Ideas"),
    FUN("Приколы", "😂", "Посмеяться и показать друзьям", "Fun"),
    OTHER("Другое", "📦", "Разобрать", "Other");

    companion object {
        fun of(key: String?): Category =
            entries.firstOrNull { it.name.equals(key?.trim(), ignoreCase = true) } ?: OTHER
    }
}
