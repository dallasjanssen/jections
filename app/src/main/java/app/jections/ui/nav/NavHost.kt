package app.jections.ui.nav

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.jections.R
import app.jections.ui.MainViewModel
import app.jections.ui.components.Confetti
import app.jections.ui.screens.calendar.CalendarScreen
import app.jections.ui.screens.calendar.DayEditScreen
import app.jections.ui.screens.levels.LevelsScreen
import app.jections.ui.screens.onboarding.OnboardingScreen
import app.jections.ui.screens.results.ResultsScreen
import app.jections.ui.screens.settings.AboutScreen
import app.jections.ui.screens.settings.AllRecordsScreen
import app.jections.ui.screens.settings.AppearanceScreen
import app.jections.ui.screens.settings.BodyScreen
import app.jections.ui.screens.settings.DataScreen
import app.jections.ui.screens.settings.HealthScreen
import app.jections.ui.screens.settings.HelpScreen
import app.jections.ui.screens.settings.MedicationEditScreen
import app.jections.ui.screens.settings.MedicationsScreen
import app.jections.ui.screens.settings.NotificationsScreen
import app.jections.ui.screens.settings.PrivacyScreen
import app.jections.ui.screens.settings.ReportScreen
import app.jections.ui.screens.settings.ResultsSettingsScreen
import app.jections.ui.screens.settings.ScheduleScreen
import app.jections.ui.screens.settings.SettingsScreen
import app.jections.ui.screens.settings.SideEffectsScreen
import app.jections.ui.screens.settings.SitesScreen
import app.jections.ui.screens.settings.SummarySettingsScreen
import app.jections.ui.screens.settings.UnitsScreen
import app.jections.ui.screens.settings.WhatsNewScreen
import app.jections.ui.screens.settings.WidgetsScreen
import app.jections.ui.screens.shots.ShotEditScreen
import app.jections.ui.screens.shots.ShotsScreen
import app.jections.ui.screens.shots.SyringeScreen
import app.jections.ui.screens.vials.VialEditScreen
import app.jections.ui.screens.vials.VialsScreen
import app.jections.ui.screens.summary.SummaryScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val SUMMARY = "summary"
    const val SHOTS = "shots"
    const val CALENDAR = "calendar"
    const val RESULTS = "results"
    const val SETTINGS = "settings"
    const val LEVELS = "levels"
    const val SYRINGE = "syringe"
    const val VIALS = "settings/vials"
    const val VIAL_EDIT = "settings/vial?id={id}"
    const val SHOT_EDIT = "shot?id={id}&planned={planned}&copy={copy}&date={date}"
    const val DAY = "day/{date}"
    const val MEDICATIONS = "settings/medications"
    const val MEDICATION_EDIT = "settings/medication?id={id}"
    const val SITES = "settings/sites"
    const val SIDE_EFFECTS = "settings/side-effects"
    const val SCHEDULE = "settings/schedule"
    const val NOTIFICATIONS = "settings/notifications"
    const val WIDGETS = "settings/widgets"
    const val HEALTH = "settings/health"
    const val BODY = "settings/body"
    const val UNITS = "settings/units"
    const val APPEARANCE = "settings/appearance"
    const val RESULTS_SETTINGS = "settings/results"
    const val SUMMARY_SETTINGS = "settings/summary"
    const val DATA = "settings/data"
    const val RECORDS = "settings/records"
    const val REPORT = "settings/report"
    const val PRIVACY = "settings/privacy"
    const val HELP = "settings/help"
    const val ABOUT = "settings/about"
    const val WHATS_NEW = "settings/whats-new"

    fun newShot(planned: Boolean = false, date: java.time.LocalDate? = null) =
        "shot?id=0&planned=$planned&copy=0&date=${date?.toString().orEmpty()}"
    fun editShot(id: Long) = "shot?id=$id&planned=false&copy=0&date="
    fun copyShot(id: Long) = "shot?id=0&planned=false&copy=$id&date="
    fun day(date: java.time.LocalDate) = "day/$date"
    fun editMedication(id: Long) = "settings/medication?id=$id"
    fun editVial(id: Long) = "settings/vial?id=$id"
}

/**
 * A destination in the bottom bar. [selectedIcon] is the filled twin of [icon].
 *
 * Both were needed because the selected tab was marked by hue alone: a pill in the light theme's
 * secondaryContainer, which measures about 1.06:1 against the surface behind it -- not a visible
 * shape, a slightly different white -- plus two dark tints for the icon that differ in hue more
 * than in tone. Filled against outlined is a difference in the mark itself, so "where am I" does
 * not depend on separating two pale greens or on the screen being held out of the sun.
 */
private data class Tab(val route: String, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Routes.SUMMARY, R.string.nav_summary, Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Tab(Routes.SHOTS, R.string.nav_shots, Icons.Outlined.Vaccines, Icons.Filled.Vaccines),
    Tab(Routes.CALENDAR, R.string.nav_calendar, Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    Tab(Routes.RESULTS, R.string.nav_results, Icons.Outlined.Insights, Icons.Filled.Insights),
    Tab(Routes.SETTINGS, R.string.nav_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
)

/** Thin navigation facade handed to screens so they don't depend on NavController directly. */
class Nav(private val c: NavHostController) {
    fun go(route: String) = c.navigate(route) { launchSingleTop = true }
    fun back() { if (!c.popBackStack()) c.navigate(Routes.SUMMARY) }
    fun tab(route: String) = c.navigate(route) {
        popUpTo(Routes.SUMMARY) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    fun finishOnboarding() = c.navigate(Routes.SUMMARY) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
}

@Composable
fun JectionsNavHost(vm: MainViewModel) {
    val loaded by vm.settingsLoaded.collectAsStateWithLifecycle()
    if (!loaded) return
    val controller = rememberNavController()
    val nav = remember(controller) { Nav(controller) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pendingDestination.collectAsStateWithLifecycle()
    val celebrate by vm.celebrate.collectAsStateWithLifecycle()
    val start = if (settings.onboardingDone) Routes.SUMMARY else Routes.ONBOARDING

    LaunchedEffect(pending, settings.onboardingDone) {
        val dest = pending ?: return@LaunchedEffect
        if (dest == Routes.PRIVACY || settings.onboardingDone) {
            nav.go(dest)
            vm.pendingDestination.value = null
        }
    }

    val entry by controller.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val showBar = tabs.any { it.route == current }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                if (showBar) NavigationBar {
                    // The tab labels are the only text naming the tabs, and five of them share a
                    // 384dp screen, so they are the one place in the app where the user's font
                    // scale cannot simply be obeyed. At 200% four of the five ellipsised to
                    // "Sum...", "Cale...", "Resu...", "Setti..." -- scaled text that no longer
                    // says anything is worse for the reader it was scaled for.
                    //
                    // Capped at 1.3 rather than pinned at 1.0: the labels still grow for someone
                    // who needs them to, up to the point where this bar runs out of width. Every
                    // other screen in the app honours the full scale, which was checked at 200%
                    // -- the chip grid, the segmented control and the stat blocks all reflow.
                    val density = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(
                            density = density.density,
                            fontScale = density.fontScale.coerceAtMost(1.3f),
                        ),
                    ) {
                    tabs.forEach { t ->
                        val selected = current == t.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.tab(t.route) },
                            icon = { Icon(if (selected) t.selectedIcon else t.icon, null) },
                            label = { Text(stringResource(t.label), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.labelSmall) },
                            alwaysShowLabel = true,
                        )
                    }
                    }
                }
            },
        ) { inner ->
            NavHost(
                controller, startDestination = start,
                // Padding alone leaves the inset unconsumed, so the per-screen Scaffold inside
                // adds the navigation bar inset a second time and every screen's content stops
                // short of the tab bar by that much -- 48dp on a phone with three-button
                // navigation. Consume the bottom inset here, where it has just been paid for.
                // Only the bottom: the screens still need the status bar inset for their own
                // top bars.
                modifier = Modifier
                    .padding(bottom = inner.calculateBottomPadding())
                    .consumeWindowInsets(PaddingValues(bottom = inner.calculateBottomPadding())),
                enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
            ) {
                composable(Routes.ONBOARDING) { OnboardingScreen(vm) { nav.finishOnboarding() } }
                composable(Routes.SUMMARY) { SummaryScreen(vm, nav) }
                composable(Routes.SHOTS) { ShotsScreen(vm, nav) }
                composable(Routes.CALENDAR) { CalendarScreen(vm, nav) }
                composable(Routes.RESULTS) { ResultsScreen(vm, nav) }
                composable(Routes.SETTINGS) { SettingsScreen(vm, nav) }
                composable(Routes.LEVELS) { LevelsScreen(vm, nav) }
                composable(
                    Routes.SHOT_EDIT,
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                        navArgument("planned") { type = NavType.BoolType; defaultValue = false },
                        navArgument("copy") { type = NavType.LongType; defaultValue = 0L },
                        navArgument("date") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { e ->
                    val a = e.arguments!!
                    ShotEditScreen(
                        shotId = a.getLong("id").takeIf { it > 0 },
                        planned = a.getBoolean("planned"),
                        copyFrom = a.getLong("copy").takeIf { it > 0 },
                        initialDate = a.getString("date")?.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                        nav = nav,
                    )
                }
                composable(Routes.DAY, arguments = listOf(navArgument("date") { type = NavType.StringType })) { e ->
                    DayEditScreen(java.time.LocalDate.parse(e.arguments!!.getString("date")), vm, nav)
                }
                composable(Routes.MEDICATIONS) { MedicationsScreen(vm, nav) }
                composable(Routes.MEDICATION_EDIT, arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                    MedicationEditScreen(e.arguments!!.getLong("id").takeIf { it > 0 }, nav)
                }
                composable(Routes.SITES) { SitesScreen(vm, nav) }
                composable(Routes.SYRINGE) {
                    // The saved vials are handed in so the calculator can notice a strength
                    // unlike any of them. The screen itself stays a pure function of its inputs.
                    val data by vm.data.collectAsStateWithLifecycle()
                    SyringeScreen(onBack = nav::back, vials = data?.vials.orEmpty())
                }
                composable(Routes.VIALS) { VialsScreen(vm, nav) }
                composable(
                    Routes.VIAL_EDIT,
                    arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L }),
                ) { entry -> VialEditScreen(entry.arguments?.getLong("id") ?: 0L, vm, nav) }
                composable(Routes.SIDE_EFFECTS) { SideEffectsScreen(vm, nav) }
                composable(Routes.SCHEDULE) { ScheduleScreen(vm, nav) }
                composable(Routes.NOTIFICATIONS) { NotificationsScreen(vm, nav) }
                composable(Routes.WIDGETS) { WidgetsScreen(vm, nav) }
                composable(Routes.HEALTH) { HealthScreen(vm, nav) }
                composable(Routes.BODY) { BodyScreen(vm, nav) }
                composable(Routes.UNITS) { UnitsScreen(vm, nav) }
                composable(Routes.APPEARANCE) { AppearanceScreen(vm, nav) }
                composable(Routes.RESULTS_SETTINGS) { ResultsSettingsScreen(vm, nav) }
                composable(Routes.SUMMARY_SETTINGS) { SummarySettingsScreen(vm, nav) }
                composable(Routes.DATA) { DataScreen(vm, nav) }
                composable(Routes.RECORDS) { AllRecordsScreen(vm, nav) }
                composable(Routes.REPORT) { ReportScreen(vm, nav) }
                composable(Routes.PRIVACY) { PrivacyScreen(nav) }
                composable(Routes.HELP) { HelpScreen(nav) }
                composable(Routes.ABOUT) { AboutScreen(nav) }
                composable(Routes.WHATS_NEW) { WhatsNewScreen(nav) }
            }
        }
        if (celebrate) Confetti { vm.celebrate.value = false }
    }
}
