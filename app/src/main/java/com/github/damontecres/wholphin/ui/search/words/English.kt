package com.github.damontecres.wholphin.ui.search.words

/** The search's words in English, always used (see [SearchLanguage]) */
internal val English =
    SearchLanguage(
        and = setOf("and", "&"),
        or = setOf("or"),
        releaseVerbs = listOf("made", "released", "filmed", "shot", "came out", "premiered", "from"),
        settingVerbs = listOf("set", "takes place", "taking place", "that takes place", "happens"),
        prepositions = setOf("in", "during"),
        articles = setOf("the"),
        between = setOf("between"),
        spanWords = setOf("to", "through", "until", "-", "–"),
        decadeEndings = mapOf("s" to "s"),
        shortForms =
            mapOf(
                "scifi" to "Science Fiction",
                "sci-fi" to "Science Fiction",
                "syfy" to "Science Fiction",
                // Two words: read as one by searchQuery
                "sci fi" to "Science Fiction",
            ),
        watchlist = setOf("on my list", "in my list", "my list", "on my watchlist", "in my watchlist", "my watchlist", "watchlist"),
        favorites =
            setOf(
                "in my favorites",
                "among my favorites",
                "my favorites",
                "favorites",
                "in my favourites",
                "my favourites",
                "favourites",
            ),
    )
