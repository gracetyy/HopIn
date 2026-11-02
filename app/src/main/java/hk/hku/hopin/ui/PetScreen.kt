package hk.hku.hopin.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.MutedPurple
import hk.hku.hopin.domain.*


@Composable
fun PetScreen(state: MainState) {

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item { PageHeading(stringResource(R.string.pet), stringResource(R.string.pet_title)) }
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Bunny(Modifier.size(140.dp))
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.pet_placeholder), color = MutedPurple)
            }
        }
        item {
            HopCard(Modifier.fillMaxWidth()) {
                Text(pluralStringResource(R.plurals.coins, state.snapshot.coinBalance, state.snapshot.coinBalance), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.pet_description), color = MutedPurple)
            }
        }
    }






}

@Composable
fun ShopScreen() {

}