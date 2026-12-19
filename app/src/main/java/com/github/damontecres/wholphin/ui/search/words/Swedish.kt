package com.github.damontecres.wholphin.ui.search.words

/** The search's words in Swedish (see [SearchLanguage]) */
internal val Swedish =
    SearchLanguage(
        and = setOf("och"),
        or = setOf("eller"),
        releaseVerbs =
            listOf(
                "gjord",
                "gjorda",
                "släppt",
                "släppta",
                "utgiven",
                "utgivna",
                "inspelad",
                "inspelade",
                "kom ut",
                "kommit ut",
                "premiär",
                "hade premiär",
                "från",
            ),
        settingVerbs =
            listOf(
                "utspelar sig",
                "utspelas",
                "som utspelar sig",
                "som utspelas",
                "utspelade sig",
                "som utspelade sig",
                "handlingen utspelar sig",
            ),
        prepositions = setOf("på", "i", "under"),
        between = setOf("mellan"),
        spanWords = setOf("till"),
        decadeEndings = mapOf("-tal" to "-talet", "-talet" to "-talet"),
        shortForms = mapOf("romkom" to "romcom"),
        watchlist = setOf("i min lista", "på min lista", "min lista", "i listan", "på listan"),
        favorites =
            setOf(
                "i mina favoriter",
                "bland mina favoriter",
                "bland favoriterna",
                "i favoriterna",
                "mina favoriter",
                "favoriter",
                "favoriterna",
            ),
        types =
            mapOf(
                "film" to "movie",
                "filmer" to "movie",
                "tv" to "series",
                "serie" to "series",
                "serier" to "series",
                "tv-serie" to "series",
                "tv-serier" to "series",
                "avsnitt" to "episode",
            ),
        typeJoins = setOf("med", "om"),
    )
