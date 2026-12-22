package ir.metromax.ui.shops

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.model.City
import ir.metromax.data.settings.shown

/** Displays the city assigned to the listing without offering a separate city picker. */
@Composable
internal fun CommerceCityField(city: City) {
    OutlinedTextField(
        city.shown(),
        onValueChange = {},
        readOnly = true,
        singleLine = true,
        label = { Text(stringResource(R.string.commerce_city)) },
        modifier = Modifier.fillMaxWidth(),
    )
}
