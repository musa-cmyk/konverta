package com.musacmyk.konverta.desktop.standar

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import com.musacmyk.standar.AppIdentity

/** An attribution text in which "Ruang Digital" opens the maker's website. */
fun kredit(teks: String, app: AppIdentity): AnnotatedString = buildAnnotatedString {
    append(teks)
    val awal = teks.indexOf(app.brand)
    if (awal >= 0) addLink(LinkAnnotation.Url(app.brandUrl, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))), awal, awal + app.brand.length)
}
