package hk.hku.hopin.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import hk.hku.hopin.R

/** Shared choices for category rendering, search and selection. */
data class CategoryIconOption(val key: String, val label: Int, val image: ImageVector)

val categoryIcons = listOf(
    CategoryIconOption("study", R.string.category_icon_study, Icons.Rounded.MenuBook),
    CategoryIconOption("fitness", R.string.category_icon_fitness, Icons.Rounded.FitnessCenter),
    CategoryIconOption("work", R.string.category_icon_work, Icons.Rounded.WorkOutline),
    CategoryIconOption("star", R.string.category_icon_star, Icons.Rounded.StarOutline),
    CategoryIconOption("heart", R.string.category_icon_heart, Icons.Rounded.FavoriteBorder),
    CategoryIconOption("place", R.string.category_icon_place, Icons.Rounded.Place),
    CategoryIconOption("music", R.string.category_icon_music, Icons.Rounded.MusicNote),
    CategoryIconOption("food", R.string.category_icon_food, Icons.Rounded.Restaurant),
    CategoryIconOption("nature", R.string.category_icon_nature, Icons.Rounded.Park),
    CategoryIconOption("art", R.string.category_icon_art, Icons.Rounded.Palette),
    CategoryIconOption("home", R.string.category_icon_home, Icons.Rounded.Home),
    CategoryIconOption("travel", R.string.category_icon_travel, Icons.Rounded.Flight),
    CategoryIconOption("school", R.string.category_icon_school, Icons.Rounded.School),
    CategoryIconOption("science", R.string.category_icon_science, Icons.Rounded.Science),
    CategoryIconOption("computer", R.string.category_icon_computer, Icons.Rounded.Computer),
    CategoryIconOption("code", R.string.category_icon_code, Icons.Rounded.Code),
    CategoryIconOption("writing", R.string.category_icon_writing, Icons.Rounded.EditNote),
    CategoryIconOption("language", R.string.category_icon_language, Icons.Rounded.Language),
    CategoryIconOption("reading", R.string.category_icon_reading, Icons.Rounded.AutoStories),
    CategoryIconOption("library", R.string.category_icon_library, Icons.Rounded.LocalLibrary),
    CategoryIconOption("running", R.string.category_icon_running, Icons.Rounded.DirectionsRun),
    CategoryIconOption("walking", R.string.category_icon_walking, Icons.Rounded.DirectionsWalk),
    CategoryIconOption("cycling", R.string.category_icon_cycling, Icons.Rounded.DirectionsBike),
    CategoryIconOption("swimming", R.string.category_icon_swimming, Icons.Rounded.Pool),
    CategoryIconOption("football", R.string.category_icon_football, Icons.Rounded.SportsSoccer),
    CategoryIconOption("basketball", R.string.category_icon_basketball, Icons.Rounded.SportsBasketball),
    CategoryIconOption("tennis", R.string.category_icon_tennis, Icons.Rounded.SportsTennis),
    CategoryIconOption("yoga", R.string.category_icon_yoga, Icons.Rounded.SelfImprovement),
    CategoryIconOption("hiking", R.string.category_icon_hiking, Icons.Rounded.Hiking),
    CategoryIconOption("dance", R.string.category_icon_dance, Icons.Rounded.Nightlife),
    CategoryIconOption("coffee", R.string.category_icon_coffee, Icons.Rounded.LocalCafe),
    CategoryIconOption("water", R.string.category_icon_water, Icons.Rounded.WaterDrop),
    CategoryIconOption("cooking", R.string.category_icon_cooking, Icons.Rounded.Kitchen),
    CategoryIconOption("shopping", R.string.category_icon_shopping, Icons.Rounded.ShoppingBag),
    CategoryIconOption("groceries", R.string.category_icon_groceries, Icons.Rounded.ShoppingCart),
    CategoryIconOption("sleep", R.string.category_icon_sleep, Icons.Rounded.Bedtime),
    CategoryIconOption("health", R.string.category_icon_health, Icons.Rounded.HealthAndSafety),
    CategoryIconOption("medicine", R.string.category_icon_medicine, Icons.Rounded.Medication),
    CategoryIconOption("hospital", R.string.category_icon_hospital, Icons.Rounded.LocalHospital),
    CategoryIconOption("pets", R.string.category_icon_pets, Icons.Rounded.Pets),
    CategoryIconOption("garden", R.string.category_icon_garden, Icons.Rounded.LocalFlorist),
    CategoryIconOption("recycle", R.string.category_icon_recycle, Icons.Rounded.Recycling),
    CategoryIconOption("cleaning", R.string.category_icon_cleaning, Icons.Rounded.CleaningServices),
    CategoryIconOption("laundry", R.string.category_icon_laundry, Icons.Rounded.LocalLaundryService),
    CategoryIconOption("family", R.string.category_icon_family, Icons.Rounded.FamilyRestroom),
    CategoryIconOption("friends", R.string.category_icon_friends, Icons.Rounded.Groups),
    CategoryIconOption("call", R.string.category_icon_call, Icons.Rounded.Call),
    CategoryIconOption("email", R.string.category_icon_email, Icons.Rounded.Email),
    CategoryIconOption("meeting", R.string.category_icon_meeting, Icons.Rounded.MeetingRoom),
    CategoryIconOption("money", R.string.category_icon_money, Icons.Rounded.Savings),
    CategoryIconOption("bank", R.string.category_icon_bank, Icons.Rounded.AccountBalance),
    CategoryIconOption("camera", R.string.category_icon_camera, Icons.Rounded.PhotoCamera),
    CategoryIconOption("film", R.string.category_icon_film, Icons.Rounded.Movie),
    CategoryIconOption("games", R.string.category_icon_games, Icons.Rounded.SportsEsports),
    CategoryIconOption("craft", R.string.category_icon_craft, Icons.Rounded.Brush),
    CategoryIconOption("guitar", R.string.category_icon_guitar, Icons.Rounded.Piano),
    CategoryIconOption("train", R.string.category_icon_train, Icons.Rounded.Train),
    CategoryIconOption("bus", R.string.category_icon_bus, Icons.Rounded.DirectionsBus),
    CategoryIconOption("car", R.string.category_icon_car, Icons.Rounded.DirectionsCar),
    CategoryIconOption("beach", R.string.category_icon_beach, Icons.Rounded.BeachAccess),
    CategoryIconOption("sun", R.string.category_icon_sun, Icons.Rounded.WbSunny),
    CategoryIconOption("mountain", R.string.category_icon_mountain, Icons.Rounded.Terrain),
    CategoryIconOption("goal", R.string.category_icon_goal, Icons.Rounded.Flag),
    CategoryIconOption("time", R.string.category_icon_time, Icons.Rounded.Schedule)
)

private val categoryIconsByKey = categoryIcons.associateBy { it.key }
fun categoryIcon(key: String): ImageVector = (categoryIconsByKey[key] ?: categoryIconsByKey.getValue("star")).image
