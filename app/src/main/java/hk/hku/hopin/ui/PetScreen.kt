package hk.hku.hopin.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import hk.hku.hopin.R
import hk.hku.hopin.domain.*
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PetShopFlowContainer(state: MainState, action: (String, String, (String?) -> Unit) -> Unit) {
    var shop by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectNewest by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var happyPetId by remember { mutableStateOf<String?>(null) }
    var happySerial by remember { mutableIntStateOf(0) }
    var pendingFeed by remember { mutableStateOf<OwnedPet?>(null) }
    var evolvingPetId by remember { mutableStateOf<String?>(null) }
    var evolutionSerial by remember { mutableIntStateOf(0) }
    val evolutionProgress = remember { Animatable(1f) }
    var renamePet by remember { mutableStateOf<OwnedPet?>(null) }
    var pendingName by rememberSaveable { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    val shopQuantities = remember { mutableStateMapOf<String, Int>() }
    LaunchedEffect(happySerial) {
        if (happySerial > 0) {
            delay(1_800)
            happyPetId = null
        }
    }
    val allPets = state.snapshot.petState.pets
    LaunchedEffect(allPets) {
        val before = pendingFeed
        val after = before?.let { previous -> allPets.firstOrNull { it.id == previous.id } }
        if (before != null && after != null && after != before) {
            pendingFeed = null
            if (after.evolution > before.evolution) {
                selectedId = after.id
                evolvingPetId = after.id
                evolutionSerial++
            }
        }
    }
    LaunchedEffect(evolutionSerial) {
        if (evolutionSerial > 0) {
            evolutionProgress.snapTo(0f)
            evolutionProgress.animateTo(1f, tween(1_800, easing = FastOutSlowInEasing))
            evolvingPetId = null
        }
    }
    val pets = allPets.filter { it.alive }
    val choosingStarter = !state.snapshot.petState.starterClaimed && allPets.isEmpty()
    LaunchedEffect(pets.size, selectNewest) {
        if (selectNewest && pets.isNotEmpty()) {
            selectedId = pets.last().id
            selectNewest = false
        }
    }
    val selected = pets.firstOrNull { it.id == selectedId } ?: pets.firstOrNull()
    val shopTotal = PetSpecies.entries.sumOf { it.price * (shopQuantities[it.name] ?: 0) } +
        PetFood.entries.sumOf { it.price * (shopQuantities[it.name] ?: 0) }
    val shopCount = shopQuantities.values.sum()
    fun runAction(command: String, item: String, onSuccess: () -> Unit = {}) {
        message = null
        val usingItem = command.startsWith("feed_") || command == "use_potion"
        val feedPetId = if (command == "feed_batch") JSONObject(item).getString("id") else item
        if (usingItem) pendingFeed = allPets.firstOrNull { it.id == feedPetId }
        action(command, item) { error ->
            message = error
            if (error != null && usingItem) pendingFeed = null
            if (error == null && (command == "buy_pet" || command == "claim_starter" || command == "buy_batch")) {
                selectNewest = command != "buy_batch" || PetSpecies.entries.any { (shopQuantities[it.name] ?: 0) > 0 }
                shopQuantities.clear()
                shop = false
            }
            if (error == null && usingItem) {
                happyPetId = feedPetId
                happySerial++
            }
            if (error == null) onSuccess()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (shop && !choosingStarter) R.string.pet_shop_title else R.string.pet_title),
                style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.pet_coin_balance, state.snapshot.coinBalance),
                style = MaterialTheme.typography.titleMedium)
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!state.snapshot.petState.serviceReady) {
            Text(stringResource(R.string.pet_service_unavailable), color = MaterialTheme.colorScheme.error)
            Button(onClick = { runAction("refresh", "") }, enabled = !state.saving) {
                Text(stringResource(R.string.retry))
            }
        } else if (choosingStarter) {
            Text(stringResource(R.string.pet_starter_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
            PetSpecies.entries.forEach { species ->
                ShopItem(species.label(), stringResource(R.string.pet_starter_free), !state.saving, species) {
                    runAction("claim_starter", species.name)
                }
            }
        } else if (shop) {
            Text(stringResource(R.string.pet_shop_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
            PetSpecies.entries.forEach { species ->
                val quantity = shopQuantities[species.name] ?: 0
                ShopItem(species.label(), stringResource(R.string.pet_pet_price, species.price),
                    !state.saving, species = species, quantity = quantity,
                    maxQuantity = if (shopTotal + species.price <= state.snapshot.coinBalance) 99 else quantity,
                    onQuantityChange = { shopQuantities[species.name] = it })
            }
            HorizontalDivider()
            PetFood.entries.forEach { food ->
                val quantity = shopQuantities[food.name] ?: 0
                val detail = if (food == PetFood.POTION) stringResource(R.string.pet_potion_detail, food.price, food.xp)
                    else stringResource(R.string.pet_food_detail, food.price, food.hunger, food.xp)
                ShopItem(food.label(), detail, !state.saving, food = food, quantity = quantity,
                    maxQuantity = if (shopTotal + food.price <= state.snapshot.coinBalance) 99 else quantity,
                    onQuantityChange = { shopQuantities[food.name] = it })
            }
            Text(stringResource(R.string.pet_total_cost, shopTotal), style = MaterialTheme.typography.titleMedium)
            Button(onClick = {
                val request = JSONObject()
                PetSpecies.entries.forEach { request.put(it.name, shopQuantities[it.name] ?: 0) }
                PetFood.entries.forEach { request.put(it.name, shopQuantities[it.name] ?: 0) }
                runAction("buy_batch", request.toString())
            }, enabled = shopCount > 0 && shopTotal <= state.snapshot.coinBalance && !state.saving,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pet_buy_selected)) }
            Button(onClick = { shopQuantities.clear(); shop = false }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.backPet))
            }
        } else {
            if (pets.isEmpty()) {
                Text(stringResource(R.string.pet_all_dead), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pets.forEach { pet ->
                        FilterChip(selected = selected?.id == pet.id, onClick = { selectedId = pet.id },
                            label = { Text(pet.name) })
                    }
                }
                selected?.let { pet ->
                    val feedQuantities = remember(pet.id) { mutableStateMapOf<String, Int>() }
                    val mealCount = feedQuantities[PetFood.MEAL.name] ?: 0
                    val feastCount = feedQuantities[PetFood.FEAST.name] ?: 0
                    val potionCount = feedQuantities[PetFood.POTION.name] ?: 0
                    val feedCount = mealCount + feastCount + potionCount
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                                if (evolvingPetId == pet.id) {
                                    EvolutionGlow(evolutionProgress.value, Modifier.fillMaxSize())
                                }
                                PetAvatar(pet.species, pet.evolution, happyPetId == pet.id,
                                    Modifier.size(200.dp), animate = true)
                            }
                            Text(pet.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${pet.species.label()} · ${stringResource(R.string.pet_level, pet.level)} · ${stringResource(R.string.pet_stage, pet.evolution)}")
                            if (evolvingPetId == pet.id) {
                                Text(stringResource(R.string.pet_evolved, pet.evolution), color = Color(0xFF8A5B00),
                                    fontWeight = FontWeight.Bold)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { pendingName = pet.name; renameError = null; renamePet = pet },
                                    enabled = !state.saving, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.pet_rename))
                                }
                                Button(onClick = {
                                    runAction("feed_batch", JSONObject().put("id", pet.id)
                                        .put("MEAL", mealCount).put("FEAST", feastCount)
                                        .put("POTION", potionCount).toString()) { feedQuantities.clear() }
                                }, enabled = feedCount > 0 && mealCount <= state.snapshot.petState.meals &&
                                    feastCount <= state.snapshot.petState.feasts &&
                                    potionCount <= state.snapshot.petState.potions && !state.saving,
                                    modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.pet_feed))
                                }
                            }
                            if (pet.alive) {
                                Text(stringResource(R.string.pet_hunger, pet.hunger))
                                LinearProgressIndicator(progress = { pet.hunger / 100f }, modifier = Modifier.fillMaxWidth())
                                Text(stringResource(R.string.pet_xp, pet.experience, pet.xpForNextLevel))
                                LinearProgressIndicator(progress = { pet.experience.toFloat() / pet.xpForNextLevel }, modifier = Modifier.fillMaxWidth())
                            } else Text(stringResource(R.string.pet_dead), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (pet.alive) {
                        Text(stringResource(R.string.pet_inventory, state.snapshot.petState.meals,
                            state.snapshot.petState.feasts, state.snapshot.petState.potions))
                        PetFood.entries.forEach { food ->
                            val owned = when (food) {
                                PetFood.MEAL -> state.snapshot.petState.meals
                                PetFood.FEAST -> state.snapshot.petState.feasts
                                PetFood.POTION -> state.snapshot.petState.potions
                            }
                            ShopItem(food.label(), stringResource(R.string.pet_owned, owned), !state.saving,
                                food = food, quantity = feedQuantities[food.name] ?: 0,
                                maxQuantity = minOf(99, owned),
                                onQuantityChange = { feedQuantities[food.name] = it })
                        }
                        Text(stringResource(R.string.pet_feed_effect,
                            25 * mealCount + 50 * feastCount,
                            4 * mealCount + 10 * feastCount + 10 * potionCount),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (allPets.size > pets.size) Text(stringResource(R.string.pet_memorial, allPets.size - pets.size),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { shop = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.goto_shop)) }
            Text(stringResource(R.string.pet_rules), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    renamePet?.let { pet ->
        val validName = runCatching { PetRules.validName(pendingName) }.getOrNull()
        AlertDialog(onDismissRequest = { if (!state.saving) renamePet = null },
            title = { Text(stringResource(R.string.pet_rename)) },
            text = { Column {
                OutlinedTextField(pendingName, { pendingName = it; renameError = null }, singleLine = true,
                    label = { Text(stringResource(R.string.pet_name)) },
                    supportingText = { Text(stringResource(R.string.pet_name_hint)) })
                renameError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = {
                TextButton(onClick = {
                    val name = validName ?: return@TextButton
                    message = null
                    action("rename_pet", JSONObject().put("id", pet.id).put("name", name).toString()) { error ->
                        renameError = error
                        if (error == null) renamePet = null
                    }
                }, enabled = validName != null && !state.saving) { Text(stringResource(R.string.pet_save_name)) }
            },
            dismissButton = { TextButton(onClick = { renamePet = null }, enabled = !state.saving) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun EvolutionGlow(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val fade = (1f - progress).coerceIn(0f, 1f)
        val radius = size.minDimension * (0.28f + 0.28f * progress)
        val gold = Color(0xFFFFD45C)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.85f * fade), gold.copy(alpha = 0.65f * fade), Color.Transparent),
                center = center, radius = radius
            ),
            radius = radius
        )
        drawCircle(gold.copy(alpha = 0.85f * fade), radius = radius * 0.88f,
            style = Stroke(width = 3.dp.toPx()))
        repeat(8) { index ->
            val angle = index * (Math.PI / 4).toFloat()
            val distance = size.minDimension * (0.25f + 0.27f * progress)
            drawCircle(Color.White.copy(alpha = fade), radius = 4.dp.toPx() * fade,
                center = Offset(center.x + cos(angle) * distance, center.y + sin(angle) * distance))
        }
    }
}

@Composable
internal fun PetSpecies.label(): String = stringResource(when (this) {
    PetSpecies.CAT -> R.string.pet_cat
    PetSpecies.DOG -> R.string.pet_dog
    PetSpecies.RABBIT -> R.string.pet_rabbit
})

@Composable
private fun PetFood.label(): String = stringResource(when (this) {
    PetFood.MEAL -> R.string.pet_meal
    PetFood.FEAST -> R.string.pet_feast
    PetFood.POTION -> R.string.pet_potion
})

@Composable
private fun ShopItem(title: String, detail: String, enabled: Boolean, species: PetSpecies? = null,
    food: PetFood? = null, quantity: Int? = null, maxQuantity: Int = 99,
    onQuantityChange: (Int) -> Unit = {}, onBuy: () -> Unit = {}) {
    Card(Modifier.fillMaxWidth()) {
        val iconSize = if (quantity == null) 64.dp else 48.dp
        Row(Modifier.fillMaxWidth().padding(if (quantity == null) 16.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            species?.let { PetAvatar(it, 1, false, Modifier.size(iconSize), animate = false) }
            food?.let { item ->
                Image(painterResource(when (item) {
                    PetFood.MEAL -> R.drawable.pet_meal_icon
                    PetFood.FEAST -> R.drawable.pet_feast_icon
                    PetFood.POTION -> R.drawable.pet_xp_potion_icon
                }), contentDescription = null, modifier = Modifier.size(iconSize))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            if (quantity == null) {
                Button(onClick = onBuy, enabled = enabled) { Text(stringResource(R.string.buy)) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val decreaseLabel = stringResource(R.string.pet_decrease_quantity, title)
                    val increaseLabel = stringResource(R.string.pet_increase_quantity, title)
                    IconButton(onClick = { onQuantityChange(quantity - 1) },
                        enabled = enabled && quantity > 0, modifier = Modifier.size(36.dp)
                            .semantics { contentDescription = decreaseLabel }) { Text("−") }
                    Text(quantity.toString(), modifier = Modifier.width(32.dp),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { onQuantityChange(quantity + 1) },
                        enabled = enabled && quantity < maxQuantity, modifier = Modifier.size(36.dp)
                            .semantics { contentDescription = increaseLabel }) { Text("+") }
                }
            }
        }
    }
}

@Composable
internal fun PetAvatar(species: PetSpecies, stage: Int, happy: Boolean, modifier: Modifier, animate: Boolean) {
    val sheet = ImageBitmap.imageResource(when (species) {
        PetSpecies.CAT -> R.drawable.pet_cat_stages
        PetSpecies.DOG -> R.drawable.pet_dog_stages
        PetSpecies.RABBIT -> R.drawable.pet_rabbit_stages
    })
    val label = species.label()
    val breath = if (animate) {
        val transition = rememberInfiniteTransition(label = "pet breathing")
        transition.animateFloat(1f, 1.04f,
            infiniteRepeatable(tween(1_700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "breath").value
    } else 1f
    val joyScale by animateFloatAsState(if (happy) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "feeding joy")
    Canvas(modifier.semantics { contentDescription = label }.graphicsLayer {
        transformOrigin = TransformOrigin(0.5f, 0.92f)
        scaleX = joyScale
        scaleY = breath * joyScale
    }) {
        val cellWidth = sheet.width / 3
        val cellHeight = sheet.height / 2
        drawImage(sheet,
            srcOffset = IntOffset((stage.coerceIn(1, 3) - 1) * cellWidth, if (happy) cellHeight else 0),
            srcSize = IntSize(cellWidth, cellHeight),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Medium)
    }
}
