package hk.hku.hopin.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.navigation.compose.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import kotlinx.serialization.Serializable

/*
@Serializable
data object ThePetScreen

@Serializable
data object ShopScreen

@Composable
fun PetScreen(state: MainState, modifier: Modifier = Modifier) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ThePetScreen,
        modifier = modifier
    ) {
        composable<ThePetScreen> {
            PetScreenContent(
                state = state,
                onNavigateToDetail = { navController.navigate(ShopScreen) }
            )
        }

        composable<ShopScreen> {
            ShopScreenContent(
                state = state,
                onBack = { navController.popBackStack() }
            )
        }
    }
}


@Composable
fun PetScreenContent( state: MainState, onNavigateToDetail: () -> Unit = {}, modifier: Modifier = Modifier) {


 */
@Composable
fun PetScreen(state: MainState){
    val scope = rememberCoroutineScope()
    val balance: Int = state.petData.c.balance
    var currentViewingPetID: Int = 0;
    var fedText = remember { mutableStateOf( "")}
    var name = remember { mutableStateOf("") }
    var hp = remember {mutableStateOf("")}
    val fedString = stringResource(R.string.fedToday)


    val totalPets = state.petData.currentlyOwnedPets.size

    LaunchedEffect(Unit) {
        if (state.petData.currentlyOwnedPets[currentViewingPetID].fed) {

        }

    }



    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            // Top image area with left/right buttons and a small display chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    currentViewingPetID--
                    if (currentViewingPetID<0) currentViewingPetID = totalPets-1
                    //show pet
                    //update all pet status
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Previous")
                }

                // Middle area: pill above the image
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                ) {
                    // Pill on the top-right OUTSIDE the image
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Text(

                                text = balance.toString(),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Image box below the pill
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE0E0E0))
                    )
                }

                IconButton(onClick = {
                    currentViewingPetID++
                    if (currentViewingPetID== totalPets) currentViewingPetID = 0

                    //update all pet status
                    //show pet
                }) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Next")
                }
            }

            // Middle wide text display
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 2.dp
            ) {
                Text(
                    text = name.value,
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // Two smaller text displays side by side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 2.dp
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {


                        Text(text = fedText.value)
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 2.dp
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = "stringResource()")
                    }
                }
            }


            Row(){
                Button(
                    onClick = {
                        //feed the pet
                        val checkFeed: Int = (state.petData.petSum[currentViewingPetID].feed(false))
                        if (checkFeed == 0){
                            //send message No Pet Feed!
                        }
                        else if (checkFeed == 1){
                            //send message Pet already Fed!
                        }
                    },
                    modifier = Modifier
                        .height(56.dp),
                    shape = RectangleShape,
                ) {
                    Text(stringResource(R.string.pet_feed))
                }

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = {
                        //feed the pet
                        val checkFeed: Int = (state.petData.petSum[currentViewingPetID].feed(true))
                        if (checkFeed == 0){
                            //send message No Pet Feed!
                        }
                        else if (checkFeed == 1){
                            //send message Pet already Fed!
                        }
                    },
                    modifier = Modifier
                        .height(56.dp),
                    shape = RectangleShape,
                ) {
                    Text(stringResource(R.string.pet_feed_super))
                }
            }


            Row(){

            }

            Row(){

            }

            //Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    //switch to shop screen



                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text(stringResource(R.string.goto_shop))
            }
        }
    }
}


@Composable
fun StoreScreen(state: MainState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // 9 squares grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(9) { index ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                    )
                    Button(
                        onClick = { /* Button below square */ },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .width(80.dp)
                            .height(36.dp)
                    ) {
                        Text("Button ${index + 1}")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Big bottom button
        Button(
            onClick = { /* Big button action */ },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("Big Bottom Button")
        }
    }
}