package com.musacmyk.konverta.convert

import com.musacmyk.standar.AppIdentity

/**
 * THE single place for Konverta's name and attribution ("Dibuat oleh musa-cmyk · Ruang Digital", "by musa-cmyk").
 * Android and Windows both read it; NOTICE (GPL-3.0 section 7b) requires it to stay on the About screen.
 */
val KONVERTA = AppIdentity(
    id = "konverta",
    name = "Konverta",
    repo = "konverta",
    author = "musa-cmyk",
    brand = "Ruang Digital",
)
