package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.BuildConfig
import app.jections.R
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SettingsRow
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt

@Composable
fun SettingsScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    ScreenScaffold(stringResource(R.string.nav_settings), onBack = null) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionHeader(stringResource(R.string.settings_group_treatment))
                SettingsRow(stringResource(R.string.settings_medications),
                    data?.let { d -> d.medications.count { it.visible }.toString() + " " + stringResource(R.string.settings_medications_visible) },
                    Icons.Outlined.Medication) { nav.go(Routes.MEDICATIONS) }
                SettingsRow(stringResource(R.string.settings_sites),
                    data?.let { d -> d.sites.count { it.visible && !it.isUnknown }.toString() + " " + stringResource(R.string.settings_sites_enabled) },
                    Icons.Outlined.TouchApp) { nav.go(Routes.SITES) }
                SettingsRow(stringResource(R.string.settings_side_effects), null, Icons.Outlined.MonitorHeart) { nav.go(Routes.SIDE_EFFECTS) }
                SettingsRow(stringResource(R.string.settings_vials),
                    data?.let { d -> d.usableVials.size.toString() + " " + stringResource(R.string.vials_in_use).lowercase() },
                    Icons.Outlined.Science) { nav.go(Routes.VIALS) }
                SettingsRow(stringResource(R.string.settings_syringe), stringResource(R.string.settings_syringe_summary),
                    Icons.Outlined.Calculate) { nav.go(Routes.SYRINGE) }
                SettingsRow(stringResource(R.string.settings_schedule),
                    pluralStringResource(R.plurals.schedule_every_days, settings.daysBetweenShots, settings.daysBetweenShots),
                    Icons.Outlined.CalendarMonth) { nav.go(Routes.SCHEDULE) }
                SettingsRow(stringResource(R.string.settings_notifications),
                    stringResource(if (data?.reminder?.enabled == true) R.string.toggle_state_on else R.string.toggle_state_off),
                    Icons.Outlined.Notifications) { nav.go(Routes.NOTIFICATIONS) }

                SectionHeader(stringResource(R.string.settings_group_you))
                SettingsRow(stringResource(R.string.settings_body),
                    settings.heightInches?.let { fmt.height(it, settings.heightUnit) } ?: stringResource(R.string.not_set),
                    Icons.Outlined.Scale) { nav.go(Routes.BODY) }
                SettingsRow(stringResource(R.string.settings_units), fmt.weightUnitLabel(settings.weightUnit), Icons.Outlined.Straighten) { nav.go(Routes.UNITS) }

                SectionHeader(stringResource(R.string.settings_group_app))
                SettingsRow(stringResource(R.string.settings_appearance), null, Icons.Outlined.Palette) { nav.go(Routes.APPEARANCE) }
                SettingsRow(stringResource(R.string.settings_summary), null, Icons.Outlined.Dashboard) { nav.go(Routes.SUMMARY_SETTINGS) }
                SettingsRow(stringResource(R.string.settings_results), null, Icons.Outlined.Insights) { nav.go(Routes.RESULTS_SETTINGS) }
                SettingsRow(stringResource(R.string.settings_widgets), null, Icons.Outlined.Widgets) { nav.go(Routes.WIDGETS) }
                // The only row on this screen with no subtitle, and the one whose name says
                // least: "Health Connect" is Android's term for the thing, not a description of
                // what tapping it does, and a reader who has not met it cannot tell whether it
                // sends their data somewhere. It reads weights in, one direction, and nothing
                // leaves -- which is worth saying before the tap rather than after it.
                SettingsRow(
                    stringResource(R.string.settings_health),
                    stringResource(R.string.settings_health_help),
                    Icons.Outlined.FavoriteBorder,
                ) { nav.go(Routes.HEALTH) }

                SectionHeader(stringResource(R.string.settings_group_data))
                SettingsRow(stringResource(R.string.settings_data), stringResource(R.string.settings_data_summary), Icons.Outlined.Storage) { nav.go(Routes.DATA) }
                SettingsRow(stringResource(R.string.settings_privacy), stringResource(R.string.settings_privacy_summary), Icons.Outlined.PrivacyTip) { nav.go(Routes.PRIVACY) }

                SectionHeader(stringResource(R.string.settings_group_about))
                SettingsRow(stringResource(R.string.settings_help), null, Icons.AutoMirrored.Outlined.HelpOutline) { nav.go(Routes.HELP) }
                SettingsRow(stringResource(R.string.settings_whats_new), null, Icons.Outlined.NewReleases) { nav.go(Routes.WHATS_NEW) }
                SettingsRow(stringResource(R.string.settings_about), BuildConfig.VERSION_NAME, Icons.Outlined.Info) { nav.go(Routes.ABOUT) }

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.disclaimer_short), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                Spacer(Modifier.height(80.dp))
            }
        }
    }
}
