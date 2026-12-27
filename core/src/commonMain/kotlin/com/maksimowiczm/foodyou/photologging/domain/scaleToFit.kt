package com.maksimowiczm.foodyou.photologging.domain

/** Digits on a scale stay readable at this size, and the upload stays small. */
const val MAX_LONG_SIDE = 1280

/** What both sides of a photo are multiplied by before it is sent. Never enlarges it. */
fun scaleToFit(width: Int, height: Int): Float =
    minOf(1f, MAX_LONG_SIDE.toFloat() / maxOf(width, height))
