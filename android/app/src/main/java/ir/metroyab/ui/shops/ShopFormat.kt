package ir.metroyab.ui.shops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ir.metroyab.util.format.persianDigits

internal fun hm(min: Int) = persianDigits("%02d:%02d".format(min / 60, min % 60))

