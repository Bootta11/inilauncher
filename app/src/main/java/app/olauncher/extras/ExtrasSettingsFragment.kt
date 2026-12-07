package app.olauncher.extras

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.olauncher.R
import app.olauncher.extras.daynight.DayNight
import app.olauncher.extras.daynight.DayNightWallpapers
import app.olauncher.extras.daynight.Phase
import app.olauncher.extras.folders.FolderStore
import app.olauncher.extras.folders.Folders
import app.olauncher.extras.labels.LabelStore
import app.olauncher.extras.labels.LabelUi
import app.olauncher.extras.search.SlotSwipes
import app.olauncher.extras.settingssearch.SettingsIndex
import app.olauncher.extras.settingssearch.SettingsScreen
import app.olauncher.extras.settingssearch.SettingsSearch
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.extras.notifications.InilauncherNotificationListener
import app.olauncher.extras.notifications.NotificationDots
import app.olauncher.extras.notifications.NotificationsDialog
import app.olauncher.extras.picker.AppPickerScreen
import app.olauncher.extras.sublist.SubListMenu
import app.olauncher.extras.sublist.SubListStore
import app.olauncher.extras.weather.WeatherPlaceDialog
import app.olauncher.extras.weather.WeatherRepository
import app.olauncher.extras.weather.WeatherWorker
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.olauncher.extras.wallpaper.DailyWallpapers
import app.olauncher.helper.showMessageDialog
import app.olauncher.extras.wallpaper.WallpaperFolders
import app.olauncher.extras.wallpaper.WallpaperSave
import app.olauncher.helper.expandVisible
import app.olauncher.helper.fadeText
import app.olauncher.helper.showNow
import androidx.core.view.children
import androidx.core.view.isVisible
import app.olauncher.extras.look.BackgroundBlur
import app.olauncher.extras.look.FontChoice
import app.olauncher.extras.privacy.HiddenAppsLock
import app.olauncher.extras.search.DrawerExtras
import app.olauncher.extras.search.SuggestedBlocklist
import app.olauncher.helper.showToast
import app.olauncher.databinding.FragmentExtrasSettingsBinding
import app.olauncher.ui.BaseFragment

/**
 * Inilauncher's Extras screen, opened from the "Extras…" row on upstream's settings
 * screen. Each feature adds its rows to one of the folding cards ([ExtrasSections]); explanations
 * stay behind each row's ⓘ, and the search box at the top finds any row.
 */
class ExtrasSettingsFragment : BaseFragment() {

    private var _binding: FragmentExtrasSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var extras: ExtrasPrefs

    /** Turns [pendingKey] on once the permission is granted. */
    private var pendingKey: String? = null
    private var pendingDenied: Int = 0
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val key = pendingKey ?: return@registerForActivityResult
        pendingKey = null
        if (granted) {
            extras.setBool(key, true)
            onEnabled(key)
        } else requireContext().showToast(getString(pendingDenied))
        populate()
    }

    /** Day/night photo picker (the system photo picker, no storage permission). */
    private var pendingPhotoPhase: Phase? = null
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        ExtrasState.awaitingSystemScreen = false
        val phase = pendingPhotoPhase ?: return@registerForActivityResult
        pendingPhotoPhase = null
        if (uri == null) return@registerForActivityResult
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            if (!DayNightWallpapers.savePhoto(context, phase, uri)) context.showToast(getString(R.string.daynight_photo_failed))
            else if (DayNight.isEnabled(context) && DayNight.now(context).phase == phase) DayNight.syncInBackground(context, force = true)
            if (_binding != null) populate()
        }
    }

    /** Daily wallpaper folder picker (the system folder picker, no storage permission). */
    private var pendingFolderDark: Boolean? = null
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        ExtrasState.awaitingSystemScreen = false
        val dark = pendingFolderDark ?: return@registerForActivityResult
        pendingFolderDark = null
        if (uri == null) return@registerForActivityResult
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val empty = withContext(Dispatchers.IO) {
                try {
                    WallpaperFolders.set(context, dark, uri)
                    WallpaperFolders.photos(context, uri).isEmpty()
                } catch (e: Exception) {
                    null
                }
            }
            when (empty) {
                null -> context.showToast(getString(R.string.daily_wallpaper_folder_failed))
                true -> context.showToast(getString(R.string.daily_wallpaper_folder_empty))
                false -> {}
            }
            // An empty folder still counts: the other one is used meanwhile
            if (empty != null) DailyWallpapers.refreshNow(context)
            if (_binding != null) populate()
        }
    }

    /** "Today's photo → Save" on Android 7–9: the photo and its row, waiting for the system's save dialog. */
    private var pendingSave: Pair<String, TextView>? = null
    private val saveWallpaper = registerForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        ExtrasState.awaitingSystemScreen = false
        val (url, value) = pendingSave ?: return@registerForActivityResult
        pendingSave = null
        if (uri == null) return@registerForActivityResult
        val context = requireContext().applicationContext
        swapText(value, getString(R.string.daily_wallpaper_saving))
        viewLifecycleOwner.lifecycleScope.launch { showSaved(value, WallpaperSave.writeTo(context, url, uri)) }
    }

    /** Backup & sharing: the file text waiting for the system's save dialog. */
    private var pendingExport: String? = null
    private val saveConfig = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        ExtrasState.awaitingSystemScreen = false
        val text = pendingExport ?: return@registerForActivityResult
        pendingExport = null
        if (uri != null) app.olauncher.extras.config.ConfigUi.save(requireContext(), uri, text)
    }
    /** True on the showcase screens themselves (their own process), where some rows are left out. */
    private val showcaseScreens get() = app.olauncher.extras.showcase.Showcase.inProcess

    /** Screenshots for exports, taken on the showcase screens (extras/showcase). */
    private val showcase = app.olauncher.extras.showcase.ShowcaseExport(this)
    private val openConfig = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        ExtrasState.awaitingSystemScreen = false
        if (uri != null && _binding != null) app.olauncher.extras.config.ConfigUi.import(this, uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExtrasSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        extras = ExtrasPrefs(requireContext())
        // The cards go after the intro card; the search box above everything
        sections = ExtrasSections(binding.scrollView, binding.extrasLayout, 1, SECTIONS, extras)
        SettingsSearch.attachExtras(this, binding.extrasLayout,
            open = { entry -> openSetting(entry.label) },
            focus = { entry -> focusSetting(entry.label) })
        populate()
        // Opened from the settings search: land on that setting once (after onResume's populate)
        if (savedInstanceState == null) pendingFocus = arguments?.getInt(SettingsSearch.ARG_FOCUS) ?: 0
        arguments?.remove(SettingsSearch.ARG_FOCUS)
    }

    /** The settings search's row to land on, 0 = none. */
    private var pendingFocus = 0

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings while we were away
        populate()
        if (pendingFocus != 0) {
            openSetting(pendingFocus)
            focusSetting(pendingFocus)
            pendingFocus = 0
        }
    }

    /**
     * Opens the card holding [label] and the row's explanation (or its parent row's while it's
     * hidden), at once: call it while the cards can't be seen (search results showing, screen opening).
     */
    private fun openSetting(@StringRes label: Int) {
        val entry = SettingsIndex.entries.firstOrNull { it.screen == SettingsScreen.EXTRAS && it.label == label } ?: return
        sections.openNow(entry.section)
        // The row's own explanation, and for a sub-row its parent's, where the words that matched usually are
        if (rowFor(label) != null) showInfoNow(label)
        if (entry.fallback != 0 && rowFor(entry.fallback) != null) showInfoNow(entry.fallback)
    }

    /** Scrolls to the row for [label] in its (already open) card and lights it up. */
    private fun focusSetting(@StringRes label: Int) {
        if (_binding == null) return
        SettingsSearch.focusExtras(binding.scrollView, sections.byTitle(), label)
    }

    private fun rowFor(@StringRes label: Int): View? =
        sections.cards.asSequence().flatMap { it.body.children }.firstOrNull { it.getTag(R.id.settings_label) == label }

    /** The cards' bodies, by section. */
    private lateinit var sections: ExtrasSections
    private val home get() = sections.body(R.string.extras_section_home)
    private val notif get() = sections.body(R.string.extras_section_notifications)
    private val sublist get() = sections.body(R.string.extras_section_sublist)
    private val search get() = sections.body(R.string.extras_section_search)
    private val appList get() = sections.body(R.string.extras_section_applist)
    private val look get() = sections.body(R.string.extras_section_look)
    private val wallpaper get() = sections.body(R.string.extras_section_wallpaper)
    private val privacy get() = sections.body(R.string.extras_section_privacy)
    private val backup get() = sections.body(R.string.extras_section_backup)

    private fun populate() {
        val bodies = sections.cards.map { it.body }
        bodies.forEach { it.removeAllViews() }

        // Home screen
        weatherRows()
        permissionToggle(home, R.string.events, ExtrasKeys.EVENTS_ENABLED,
            Manifest.permission.READ_CALENDAR, R.string.events_need_permission)
        addInfo(home, R.string.events_hint)
        toggle(home, R.string.note_on_home, ExtrasKeys.NOTE_ENABLED)
        if (!showcaseScreens) { // the widget host belongs to the launcher
            toggle(home, R.string.widgets, ExtrasKeys.WIDGETS_ENABLED) { Folders.notifyChanged() }
            addInfo(home, R.string.widgets_hint)
        }

        // Notifications & media
        notificationAccessToggle(notif, R.string.notifications_on_home, ExtrasKeys.NOTIFICATIONS_ENABLED)
        addInfo(notif, R.string.notifications_hint)
        notificationDotRows()
        notificationAccessToggle(notif, R.string.media_controls, ExtrasKeys.MEDIA_ENABLED)
        addInfo(notif, R.string.media_hint)

        // Sub list
        subListRows()

        // Search, App list
        searchRows()
        appListRows()
        val folderCount = FolderStore(requireContext()).all().size
        addRow(appList, R.string.folders, resources.getQuantityString(R.plurals.folder_count, folderCount, folderCount)) {}
            .custom(folderCount > 0)
        addInfo(appList, R.string.folders_hint)
        val labelCount = LabelStore(requireContext()).all().size
        addRow(appList, R.string.labels, resources.getQuantityString(R.plurals.label_count, labelCount, labelCount)) {
            LabelUi.manage(requireContext()) { if (_binding != null) populate() }
        }.custom(labelCount > 0)
        addInfo(appList, R.string.labels_hint)
        addRow(appList, R.string.labels_suggest, "›") {
            LabelUi.suggest(requireContext()) { if (_binding != null) populate() }
        }
        addInfo(appList, R.string.labels_suggest_hint)

        // Look
        addRow(look, R.string.font, getString(FontChoice.current(extras).label)) { anchor ->
            choose(anchor, FontChoice.entries.map { getString(it.label) }) { index ->
                extras.setString(ExtrasKeys.FONT, FontChoice.entries[index].name)
                requireActivity().recreate()
            }
        }.custom(FontChoice.current(extras) != FontChoice.DEFAULT)
        addInfo(look, R.string.font_bold_hint)
        if (BackgroundBlur.isSupported(requireActivity())) {
            toggle(look, R.string.background_blur, ExtrasKeys.BLUR) { BackgroundBlur.refresh(requireActivity()) }
            addInfo(look, R.string.background_blur_hint)
        } else {
            addRow(look, R.string.background_blur, getString(R.string.off)) {}
            addNote(look, R.string.background_blur_unsupported)
        }
        toggle(look, R.string.force_eink, ExtrasKeys.FORCE_EINK) { requireActivity().recreate() }
        addInfo(look, R.string.force_eink_hint)
        toggle(look, R.string.gesture_motion, ExtrasKeys.GESTURE_MOTION)
        addInfo(look, R.string.gesture_motion_hint)

        // Wallpaper
        dailyWallpaperRows()
        dayNightRows()

        // Privacy & security, Backup & sharing: only in the real launcher (the showcase shares its files folder)
        if (showcaseScreens) {
            addNote(privacy, R.string.showcase_not_here)
            addNote(backup, R.string.showcase_not_here)
        } else {
            lockRow()
            addInfo(privacy, R.string.lock_hidden_apps_hint)
            backupRows()
        }

        bodies.forEach { if (it.childCount == 0) addNote(it, R.string.extras_nothing_yet) }
        sections.refreshSummaries()
        if (app.olauncher.BuildConfig.DEBUG) warnUnindexedRows(bodies)

        // Version line, so testers can tell builds apart (selectable)
        binding.versionLine.text = getString(R.string.version_line, app.olauncher.versionLine)
    }

    /** Debug builds: a row the settings search can't find means SettingsIndex needs an entry. */
    private fun warnUnindexedRows(sections: List<LinearLayout>) {
        val indexed = SettingsIndex.entries.filter { it.screen == SettingsScreen.EXTRAS }.map { it.label }.toSet()
        sections.flatMap { s -> (0 until s.childCount).map { s.getChildAt(it) } }
            .mapNotNull { it.getTag(R.id.settings_label) as? Int }
            .filter { it !in indexed }
            .forEach { android.util.Log.w("SettingsIndex", "Extras row missing from SettingsIndex: ${resources.getResourceEntryName(it)}") }
    }

    /** "Lock hidden apps": turning it on needs a screen lock, turning it off needs that lock opened. */
    private fun lockRow() {
        addRow(privacy, R.string.lock_hidden_apps, onOff(HiddenAppsLock.isEnabled(requireContext()))) { value ->
            val context = requireContext()
            if (!HiddenAppsLock.isEnabled(context)) {
                if (!HiddenAppsLock.canAuthenticate(context)) return@addRow context.showToast(getString(R.string.lock_no_screen_lock))
                extras.setBool(ExtrasKeys.LOCK_HIDDEN_APPS, true)
                HiddenAppsLock.relock()
                value.text = onOff(true)
                return@addRow
            }
            val turnOff = {
                extras.setBool(ExtrasKeys.LOCK_HIDDEN_APPS, false)
                // Also after the lock prompt, which answers after the row's own summary refresh
                if (_binding != null) { value.text = onOff(false); sections.refreshSummaries() }
            }
            if (HiddenAppsLock.isUnlocked(context)) turnOff()
            else HiddenAppsLock.unlock(this, R.string.lock_prompt_subtitle_off) { turnOff() }
        }
    }

    private fun weatherRows() {
        val section = home
        val repo = WeatherRepository(requireContext())
        addRow(section, R.string.weather, onOff(repo.isEnabled())) { anchor ->
            if (repo.isEnabled()) {
                extras.setBool(ExtrasKeys.WEATHER_ENABLED, false)
                WeatherWorker.cancel(requireContext())
                populate()
            } else if (repo.manualPlace() != null || repo.hasLocationPermission()) {
                extras.setBool(ExtrasKeys.WEATHER_ENABLED, true)
                onEnabled(ExtrasKeys.WEATHER_ENABLED)
                populate()
            } else {
                // Without location access you can still pick a city by name
                choose(anchor, listOf(getString(R.string.weather_place_auto), getString(R.string.weather_place_search))) { i ->
                    if (i == 0) {
                        pendingKey = ExtrasKeys.WEATHER_ENABLED
                        pendingDenied = R.string.weather_need_location
                        askPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    } else WeatherPlaceDialog.show(requireContext(), viewLifecycleOwner.lifecycleScope, repo) {
                        extras.setBool(ExtrasKeys.WEATHER_ENABLED, true)
                        onEnabled(ExtrasKeys.WEATHER_ENABLED)
                    }
                }
            }
        }
        if (repo.isEnabled()) {
            addRow(section, R.string.weather_place, repo.manualPlace()?.name ?: getString(R.string.weather_place_auto)) { anchor ->
                choose(anchor, listOf(getString(R.string.weather_place_auto), getString(R.string.weather_place_search))) { i ->
                    if (i == 0) {
                        repo.setManualPlace(null)
                        if (!repo.hasLocationPermission()) {
                            pendingKey = ExtrasKeys.WEATHER_ENABLED
                            pendingDenied = R.string.weather_need_location
                            askPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        refreshWeather()
                    } else WeatherPlaceDialog.show(requireContext(), viewLifecycleOwner.lifecycleScope, repo) {
                        refreshWeather()
                    }
                }
            }
            addRow(section, R.string.weather_units, getString(if (repo.useFahrenheit()) R.string.weather_fahrenheit else R.string.weather_celsius)) { anchor ->
                choose(anchor, listOf(getString(R.string.weather_celsius), getString(R.string.weather_fahrenheit))) { i ->
                    extras.setBool(ExtrasKeys.WEATHER_FAHRENHEIT, i == 1)
                    refreshWeather()
                }
            }
            val appLabel = extras.string(ExtrasKeys.WEATHER_APP)?.let { NotificationsDialog.appLabel(requireContext(), it) }
            addRow(section, R.string.weather_app, appLabel ?: getString(R.string.weather_app_none)) {
                AppPickerScreen.pickOne(requireContext(), getString(R.string.weather_app), getString(R.string.weather_app_none)) { app ->
                    extras.setString(ExtrasKeys.WEATHER_APP, app?.packageName)
                    if (_binding != null) populate()
                }
            }
        }
        addInfo(section, R.string.weather_hint, owner = R.string.weather)
        if (repo.isEnabled()) addNote(section, R.string.weather_attribution)
    }

    /** Where upstream's daily wallpaper comes from: our list, or the user's light and dark folders. */
    private fun dailyWallpaperRows() {
        val section = wallpaper
        val context = requireContext()
        val folders = DailyWallpapers.usesFolders(context)
        val options = listOf(getString(R.string.daily_wallpaper_from_list), getString(R.string.daily_wallpaper_from_folders))
        addRow(section, R.string.daily_wallpaper_photos, options[if (folders) 1 else 0]) { anchor ->
            choose(anchor, options) { i ->
                if ((i == 1) == folders) return@choose
                DailyWallpapers.setSource(context, i == 1)
                populate()
            }
        }.custom(folders)
        if (folders) {
            folderRow(R.string.daily_wallpaper_light_folder, dark = false)
            folderRow(R.string.daily_wallpaper_dark_folder, dark = true)
        }
        addInfo(section, if (folders) R.string.daily_wallpaper_folders_hint else R.string.daily_wallpaper_list_hint, owner = R.string.daily_wallpaper_photos)
        saveTodayRow()
    }

    /** "Today's photo → Save": only while the wallpaper is a list photo (folder photos are already the user's). */
    private fun saveTodayRow() {
        val context = requireContext()
        val url = WallpaperSave.current(context) ?: return
        var busy = false
        addRow(wallpaper, R.string.daily_wallpaper_today, getString(R.string.daily_wallpaper_save)) { value ->
            if (busy) return@addRow
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                pendingSave = url to value
                // The save dialog stops the launcher, which would otherwise go home and drop the result
                ExtrasState.awaitingSystemScreen = true
                saveWallpaper.launch(WallpaperSave.fileName(url))
                return@addRow
            }
            busy = true
            swapText(value, getString(R.string.daily_wallpaper_saving))
            val app = context.applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                showSaved(value, WallpaperSave.saveToGallery(app, url))
                busy = false
            }
        }
        addInfo(wallpaper, R.string.daily_wallpaper_save_hint)
    }

    private fun showSaved(value: TextView, result: WallpaperSave.Result) {
        if (_binding == null) return
        when (result) {
            WallpaperSave.Result.SAVED -> swapText(value, getString(R.string.daily_wallpaper_saved))
            WallpaperSave.Result.ALREADY_SAVED -> swapText(value, getString(R.string.daily_wallpaper_already_saved))
            WallpaperSave.Result.FAILED -> {
                swapText(value, getString(R.string.daily_wallpaper_save))
                requireContext().showToast(getString(R.string.daily_wallpaper_save_failed))
            }
        }
    }

    /** Fades a row's value out and back in with the new text; the row resizes smoothly. Instant with animations off. */
    private fun swapText(value: TextView, text: String) = value.fadeText(text)

    private fun folderRow(@StringRes label: Int, dark: Boolean) {
        val context = requireContext()
        val tree = WallpaperFolders.folder(context, dark)
        val value = when {
            tree == null -> getString(R.string.daily_wallpaper_choose_folder)
            else -> WallpaperFolders.name(context, tree) ?: getString(R.string.daily_wallpaper_folder_gone)
        }
        addRow(wallpaper, label, value) { anchor ->
            val launchPicker = {
                pendingFolderDark = dark
                // The picker stops the launcher, which would otherwise go home and drop the result
                ExtrasState.awaitingSystemScreen = true
                pickFolder.launch(tree)
            }
            if (tree == null) return@addRow launchPicker()
            choose(anchor, listOf(getString(R.string.daily_wallpaper_other_folder), getString(R.string.daily_wallpaper_remove_folder))) { i ->
                if (i == 0) launchPicker()
                else {
                    WallpaperFolders.clear(context, dark)
                    DailyWallpapers.refreshNow(context)
                    populate()
                }
            }
        }
    }

    /** "Day & night by sun": the toggle, where the times come from, and the two wallpapers. */
    private fun dayNightRows() {
        val section = wallpaper
        val context = requireContext()
        val repo = WeatherRepository(context)
        val enabled = DayNight.isEnabled(context)
        addRow(section, R.string.daynight, onOff(enabled)) { anchor ->
            when {
                enabled -> {
                    DayNight.turnOff(context)
                    populate()
                }
                extras.bool(ExtrasKeys.DAYNIGHT_FIXED) || DayNight.coordinates(context) != null || repo.hasLocationPermission() -> {
                    extras.setBool(ExtrasKeys.DAYNIGHT_ENABLED, true)
                    onEnabled(ExtrasKeys.DAYNIGHT_ENABLED)
                    populate()
                }
                else -> chooseSunSource(anchor) {
                    extras.setBool(ExtrasKeys.DAYNIGHT_ENABLED, true)
                    onEnabled(ExtrasKeys.DAYNIGHT_ENABLED)
                }
            }
        }
        if (enabled) {
            addRow(section, R.string.daynight_times, sunTimesText()) { anchor -> chooseSunSource(anchor) { onEnabled(ExtrasKeys.DAYNIGHT_ENABLED) } }
            wallpaperRow(R.string.daynight_day_wallpaper, Phase.DAY)
            wallpaperRow(R.string.daynight_night_wallpaper, Phase.NIGHT)
        }
        addInfo(section, R.string.daynight_hint, owner = R.string.daynight)
    }

    private fun sunTimesText(): String {
        val context = requireContext()
        val format = android.text.format.DateFormat.getTimeFormat(context)
        DayNight.today(context)?.let {
            return getString(R.string.daynight_times_sun, format.format(java.util.Date(it.sunriseMs)), format.format(java.util.Date(it.sunsetMs)))
        }
        if (DayNight.coordinates(context) != null) return getString(R.string.daynight_times_polar)
        return getString(R.string.daynight_times_fixed, minutesText(DayNight.dayStart(context)), minutesText(DayNight.nightStart(context)))
    }

    private fun minutesText(minutes: Int): String {
        val time = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, minutes / 60)
            set(java.util.Calendar.MINUTE, minutes % 60)
        }
        return android.text.format.DateFormat.getTimeFormat(requireContext()).format(time.time)
    }

    /** My location / search a city (shared with weather) / fixed times. [onChosen] runs once a source is set. */
    private fun chooseSunSource(anchor: View, onChosen: () -> Unit) {
        val repo = WeatherRepository(requireContext())
        val options = listOf(getString(R.string.weather_place_auto), getString(R.string.weather_place_search), getString(R.string.daynight_fixed_times))
        choose(anchor, options) { i ->
            when (i) {
                0 -> {
                    extras.setBool(ExtrasKeys.DAYNIGHT_FIXED, false)
                    repo.setManualPlace(null)
                    if (repo.hasLocationPermission()) {
                        onChosen()
                        populate()
                    } else {
                        // Granting it turns the feature on (onEnabled syncs); denied keeps the fixed times
                        pendingKey = ExtrasKeys.DAYNIGHT_ENABLED
                        pendingDenied = R.string.daynight_need_location
                        askPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }
                1 -> WeatherPlaceDialog.show(requireContext(), viewLifecycleOwner.lifecycleScope, repo) {
                    extras.setBool(ExtrasKeys.DAYNIGHT_FIXED, false)
                    onChosen()
                    if (_binding != null) populate()
                }
                else -> pickTime(R.string.daynight_day_starts, DayNight.dayStart(requireContext())) { day ->
                    pickTime(R.string.daynight_night_starts, DayNight.nightStart(requireContext())) { night ->
                        extras.setInt(ExtrasKeys.DAYNIGHT_DAY_START, day)
                        extras.setInt(ExtrasKeys.DAYNIGHT_NIGHT_START, night)
                        extras.setBool(ExtrasKeys.DAYNIGHT_FIXED, true)
                        onChosen()
                        if (_binding != null) populate()
                    }
                }
            }
        }
    }

    private fun pickTime(@StringRes title: Int, minutes: Int, onPicked: (Int) -> Unit) {
        android.app.TimePickerDialog(requireContext(), { _, hour, minute -> onPicked(hour * 60 + minute) },
            minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(requireContext())
        ).apply { setTitle(title) }.also { it.show(); app.olauncher.extras.HomeButton.track(it) }
    }

    private fun wallpaperRow(@StringRes label: Int, phase: Phase) {
        val context = requireContext()
        val value = when {
            DayNightWallpapers.hasPhoto(context, phase) -> R.string.daynight_wallpaper_photo
            app.olauncher.data.Prefs(context).dailyWallpaper -> R.string.daynight_wallpaper_daily
            else -> R.string.daynight_wallpaper_unchanged
        }
        addRow(wallpaper, label, getString(value)) { anchor ->
            val launchPicker = {
                pendingPhotoPhase = phase
                // The picker stops the launcher, which would otherwise go home and drop the result
                ExtrasState.awaitingSystemScreen = true
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (!DayNightWallpapers.hasPhoto(context, phase)) return@addRow launchPicker()
            choose(anchor, listOf(getString(R.string.daynight_pick_photo), getString(R.string.daynight_remove_photo))) { i ->
                if (i == 0) launchPicker()
                else {
                    DayNightWallpapers.removePhoto(context, phase)
                    populate()
                }
            }
        }
    }

    /** The dot options, shown while "Notifications on home screen" is on. */
    private fun notificationDotRows() {
        if (!extras.bool(ExtrasKeys.NOTIFICATIONS_ENABLED) || !InilauncherNotificationListener.isAccessGranted(requireContext())) return
        val section = notif
        toggle(section, R.string.notifications_line, ExtrasKeys.NOTIFICATIONS_NO_LINE, inverted = true)
        toggle(section, R.string.notification_dots, ExtrasKeys.NOTIFICATIONS_NO_DOTS, inverted = true)
        choice(section, R.string.notification_dot_style, ExtrasKeys.NOTIFICATION_DOT_STYLE, listOf(
            NotificationDots.STYLE_DOT to R.string.notification_dot_style_dot,
            NotificationDots.STYLE_COUNT to R.string.notification_dot_style_count,
        ))
        toggle(section, R.string.notification_dots_folders, ExtrasKeys.NOTIFICATION_DOTS_FOLDERS)
        addInfo(section, R.string.notification_dots_hint, owner = R.string.notification_dots)
    }

    /** The home sub list: on/off, then its apps and looks (also on the long-press menu of its button). */
    private fun subListRows() {
        val section = sublist
        toggle(section, R.string.sublist, ExtrasKeys.SUBLIST_ENABLED) { populate() }
        val store = SubListStore(requireContext())
        if (store.enabled) {
            addRow(section, R.string.sublist_apps, store.apps().size.toString()) {
                SubListMenu.chooseApps(requireContext()) { if (_binding != null) populate() }
            }
            choice(section, R.string.sublist_button, ExtrasKeys.SUBLIST_BUTTON, SubListMenu.BUTTONS)
            choice(section, R.string.sublist_style, ExtrasKeys.SUBLIST_STYLE, SubListMenu.STYLES)
            toggle(section, R.string.sublist_free, ExtrasKeys.SUBLIST_FREE)
            addInfo(section, R.string.sublist_free_hint)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                toggle(section, R.string.sublist_auto, ExtrasKeys.SUBLIST_AUTO, canEnable = ::usageAccess)
                addInfo(section, R.string.sublist_auto_hint)
            }
        }
        addInfo(section, R.string.sublist_hint, owner = R.string.sublist)
    }

    private fun searchRows() {
        val section = search
        permissionToggle(section, R.string.search_contacts, ExtrasKeys.SEARCH_CONTACTS,
            Manifest.permission.READ_CONTACTS, R.string.search_contacts_need)
        addInfo(section, R.string.search_contacts_hint)
        toggle(section, R.string.search_calculator, ExtrasKeys.SEARCH_CALCULATOR)
        addInfo(section, R.string.search_calculator_hint)
        toggle(section, R.string.search_web, ExtrasKeys.SEARCH_WEB)
        addInfo(section, R.string.search_web_hint)
        toggle(section, R.string.search_hold_toggle, ExtrasKeys.SEARCH_HOLD_TOGGLE)
        addInfo(section, R.string.search_hold_toggle_hint)
        toggle(section, R.string.search_hold_actions, ExtrasKeys.SEARCH_HOLD_ACTIONS)
        addInfo(section, R.string.search_hold_actions_hint)
        toggle(section, R.string.search_shortcuts, ExtrasKeys.SEARCH_SHORTCUTS)
        addInfo(section, R.string.search_shortcuts_hint)
    }

    private fun appListRows() {
        val section = appList
        toggle(section, R.string.az_scroller, ExtrasKeys.AZ_SCROLLER)
        choice(section, R.string.az_side, ExtrasKeys.AZ_SIDE, listOf(
            "" to R.string.az_side_auto, DrawerExtras.SIDE_LEFT to R.string.az_side_left, DrawerExtras.SIDE_RIGHT to R.string.az_side_right,
        ))
        choice(section, R.string.az_height, ExtrasKeys.AZ_HEIGHT, listOf(
            "" to R.string.az_height_full, DrawerExtras.HEIGHT_THUMB to R.string.az_height_thumb,
        ))
        addInfo(section, R.string.az_scroller_hint, owner = R.string.az_scroller)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            toggle(section, R.string.suggested_apps, ExtrasKeys.SUGGESTED_APPS, canEnable = ::usageAccess)
            addInfo(section, R.string.suggested_apps_hint)
            addRow(section, R.string.suggested_no_suggest, SuggestedBlocklist.summary(requireContext())) { value ->
                SuggestedBlocklist.choose(requireContext()) {
                    if (_binding != null) value.text = SuggestedBlocklist.summary(requireContext())
                }
            }
            addInfo(section, R.string.suggested_no_suggest_hint)
            toggle(section, R.string.sort_by_usage, ExtrasKeys.SORT_BY_USAGE, canEnable = ::usageAccess)
            addInfo(section, R.string.sort_by_usage_hint)
        }

        addRow(section, R.string.slot_swipes, "") { showSlotSwipes() }
        addInfo(section, R.string.slot_swipes_hint)
    }

    /** Export, import and undo of the launcher's configuration (extras/config). */
    private fun backupRows() {
        val section = backup
        addRow(section, R.string.config_export, "") {
            app.olauncher.extras.config.ConfigDialogs.export(requireContext(),
                onSave = { text, name, shots ->
                    if (shots) showcase.export(text, name, share = false) else {
                        pendingExport = text
                        ExtrasState.awaitingSystemScreen = true
                        saveConfig.launch(name)
                    }
                },
                onShare = { text, name, shots ->
                    if (shots) showcase.export(text, name, share = true)
                    else app.olauncher.extras.config.ConfigUi.share(this, text, name)
                },
                onShowcase = { showcase.editor() })
        }
        addInfo(section, R.string.config_export_hint)
        addRow(section, R.string.config_import, "") {
            ExtrasState.awaitingSystemScreen = true
            openConfig.launch(arrayOf("application/json", "application/zip", "text/plain", "application/octet-stream"))
        }
        addInfo(section, R.string.config_import_hint)
        if (app.olauncher.extras.config.LauncherConfig.canUndo(requireContext())) {
            addRow(section, R.string.config_undo, "") { app.olauncher.extras.config.ConfigUi.undo(this) }
        }
        addRow(section, R.string.showcase_title, "") { showcase.editor() }
        addInfo(section, R.string.showcase_row_hint)
    }

    /** Usage access, granted on the same system screen upstream uses for screen time. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun usageAccess(): Boolean = requireContext().appUsagePermissionGranted().also {
        if (!it) startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    private fun showSlotSwipes() {
        val prefs = app.olauncher.data.Prefs(requireContext())
        val names = listOf(prefs.appName1, prefs.appName2, prefs.appName3, prefs.appName4,
            prefs.appName5, prefs.appName6, prefs.appName7, prefs.appName8).take(prefs.homeAppsNum)
        val entries = names.mapIndexed { i, name -> i + 1 to name.ifBlank { getString(R.string.slot_swipes_empty_slot, i + 1) } }
            .flatMap { (slot, name) -> listOf(Triple(slot, true, name), Triple(slot, false, name)) }
        val labels = entries.map { (slot, left, name) ->
            val target = SlotSwipes.target(requireContext(), slot, left)?.let { NotificationsDialog.appLabel(requireContext(), it) }
                ?: getString(R.string.slot_swipes_none)
            getString(if (left) R.string.slot_swipes_left else R.string.slot_swipes_right, name) + " → " + target
        }
        ListDialog.show(requireContext(), getString(R.string.slot_swipes), labels) { i ->
            val (slot, left, _) = entries[i]
            AppPickerScreen.pickOne(requireContext(), labels[i].substringBefore(" → "), getString(R.string.slot_swipes_none)) { app ->
                SlotSwipes.setTarget(requireContext(), slot, left, app?.packageName)
            }
        }
    }

    private fun refreshWeather() {
        val repo = WeatherRepository(requireContext())
        repo.clearCache()
        viewLifecycleOwner.lifecycleScope.launch {
            repo.refresh(force = true)
            if (_binding != null) populate()
        }
        populate()
    }

    private fun onEnabled(key: String) {
        if (key == ExtrasKeys.DAYNIGHT_ENABLED) {
            DayNight.syncInBackground(requireContext(), force = true)
            if (DayNightWallpapers.noneSet(requireContext())) offerDailyWallpaper()
        }
        if (key == ExtrasKeys.WEATHER_ENABLED) {
            WeatherWorker.schedule(requireContext())
            refreshWeather()
        }
    }

    /** Day & night without any wallpaper to switch: offer the daily wallpaper (light by day, dark at night). */
    private fun offerDailyWallpaper() {
        val context = requireContext()
        val dialog = context.showMessageDialog(
            R.string.daynight_offer_daily_title, R.string.daynight_offer_daily_message, R.string.daynight_offer_daily_action
        ) {
            val appContext = context.applicationContext
            app.olauncher.data.Prefs(appContext).dailyWallpaper = true
            DailyWallpapers.refreshNow(appContext)
            if (_binding != null) populate()
        }
        app.olauncher.extras.HomeButton.track(dialog)
    }

    private fun onOff(on: Boolean) = getString(if (on) R.string.on else R.string.off)

    /** A toggle that needs a runtime [permission] first. */
    private fun permissionToggle(section: LinearLayout, @StringRes label: Int, key: String, permission: String, @StringRes denied: Int) {
        addRow(section, label, onOff(extras.bool(key))) {
            if (extras.bool(key)) {
                extras.setBool(key, false)
                populate()
            } else if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
                extras.setBool(key, true)
                populate()
            } else {
                pendingKey = key
                pendingDenied = denied
                askPermission.launch(permission)
            }
        }
    }

    /** A toggle that needs Notification access, which is granted in system settings. */
    private fun notificationAccessToggle(section: LinearLayout, @StringRes label: Int, key: String) {
        val granted = InilauncherNotificationListener.isAccessGranted(requireContext())
        addRow(section, label, onOff(extras.bool(key) && granted)) {
            if (extras.bool(key) && granted) {
                extras.setBool(key, false)
                populate()
                return@addRow
            }
            extras.setBool(key, true)
            if (!granted) {
                requireContext().showToast(getString(R.string.notifications_grant))
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            populate()
        }
    }

    /**
     * An On/Off row for a boolean extra. [canEnable] can refuse turning it on. [inverted] is for
     * "off" keys (e.g. NOTIFICATIONS_NO_LINE): the row shows On while the key is false.
     */
    private fun toggle(
        section: LinearLayout,
        @StringRes label: Int,
        key: String,
        canEnable: () -> Boolean = { true },
        inverted: Boolean = false,
        onChanged: () -> Unit = {},
    ) {
        fun isOn() = extras.bool(key) != inverted
        fun valueText() = getString(if (isOn()) R.string.on else R.string.off)
        addRow(section, label, valueText()) { value ->
            val turnOn = !isOn()
            if (turnOn && !canEnable()) return@addRow
            extras.setBool(key, turnOn != inverted)
            value.text = valueText()
            onChanged()
        }
    }

    /** A row whose value is one of [options] (saved value → label), stored under [key]. */
    private fun choice(section: LinearLayout, @StringRes label: Int, key: String, options: List<Pair<String, Int>>) {
        fun valueText() = getString((options.firstOrNull { it.first == extras.string(key).orEmpty() } ?: options.first()).second)
        addRow(section, label, valueText()) { value ->
            choose(value, options.map { getString(it.second) }) { i ->
                extras.setString(key, options[i].first.ifEmpty { null })
                value.text = valueText()
            }
        }
    }

    /** A popup list anchored to a row's value. */
    private fun choose(anchor: View, options: List<String>, onChosen: (Int) -> Unit) {
        // Upstream's styled popup, hanging off the end edge like its settings menus
        anchor.showChoices(options, onChosen)
    }

    /**
     * A row with a [label] and a current [value]; tapping it runs [onClick]. The value takes the space
     * left after the label and wraps there, so a long value never runs over the label.
     */
    fun addRow(section: LinearLayout, @StringRes label: Int, value: CharSequence, onClick: (TextView) -> Unit): TextView {
        val gap = (8 * resources.displayMetrics.density).toInt()
        val row = object : LinearLayout(requireContext()) {
            // The value takes the space left after the label and wraps there, but always keeps room for
            // its longest word (up to half the row), so a long label and its ⓘ never break it mid-word
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = MeasureSpec.getSize(widthMeasureSpec)
                if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && childCount >= 2) {
                    val label = getChildAt(0) as TextView
                    val value = getChildAt(childCount - 1) as TextView
                    val info = if (childCount > 2) getChildAt(1) else null
                    val longestWord = value.text.split(' ').maxOfOrNull { value.paint.measureText(it) }?.toInt() ?: 0
                    val valueWant = minOf(longestWord + value.paddingLeft + value.paddingRight, width / 2)
                    val infoWidth = info?.let { maxOf(it.minimumWidth, it.measuredWidth) } ?: 0
                    val margins = children.sumOf { (it.layoutParams as MarginLayoutParams).let { lp -> lp.marginStart + lp.marginEnd } }
                    val max = (width - paddingLeft - paddingRight - valueWant - infoWidth - margins).coerceAtLeast(width / 4)
                    // Setting it asks for another layout: only when it changes
                    if (label.maxWidth != max) label.maxWidth = max
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = resources.getDimensionPixelSize(R.dimen.extras_row_gap) }
        val labelView = TextView(requireContext(), null, 0, R.style.ExtrasRowLabel).apply { setText(label) }
        val valueView = TextView(requireContext(), null, 0, R.style.ExtrasRowValue).apply {
            text = value
            gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
        }
        row.addView(labelView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = gap })
        row.addView(valueView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 2 * gap })
        row.setOnClickListener {
            onClick(valueView)
            // Toggles change their value in place: keep the card's summary in step
            if (_binding != null) sections.refreshSummaries()
        }
        row.setTag(R.id.settings_label, label) // found by the settings search
        section.addView(row)
        return valueView
    }

    /** Explanations opened with ⓘ, by their row's label; kept while the screen is open. */
    private val openInfos = mutableSetOf<Int>()

    /**
     * An explanation for the row labelled [owner] (by default the last row added): hidden until the
     * row's ⓘ is tapped, and placed right under that row.
     */
    fun addInfo(section: LinearLayout, @StringRes text: Int, @StringRes owner: Int = 0): TextView {
        val row = (if (owner != 0) section.children.firstOrNull { it.getTag(R.id.settings_label) == owner }
            else section.children.lastOrNull { it.getTag(R.id.settings_label) != null }) as? LinearLayout
        val label = row?.getTag(R.id.settings_label) as? Int
        val hint = hintView(text)
        if (row == null || label == null) {
            section.addView(hint, hintParams())
            return hint
        }
        @Suppress("UNCHECKED_CAST")
        val hints = (row.getTag(R.id.extras_row_info) as? MutableList<TextView>) ?: mutableListOf<TextView>().also {
            row.setTag(R.id.extras_row_info, it)
            row.addView(infoButton(row, label, it), 1)
        }
        // Right under the row, after any explanations it already has
        section.addView(hint, section.indexOfChild(hints.lastOrNull() ?: row) + 1, hintParams())
        hints += hint
        hint.isVisible = label in openInfos
        return hint
    }

    /** The ⓘ after a row's label: shows or hides the row's explanations. It has its own touch target, so the row still toggles. */
    private fun infoButton(row: LinearLayout, @StringRes label: Int, hints: List<TextView>): TextView {
        val dp = resources.displayMetrics.density
        return TextView(requireContext(), null, 0, R.style.ExtrasRowHint).apply {
            text = "ⓘ"
            textSize = 16f
            gravity = android.view.Gravity.CENTER
            // A 48dp touch target; the negative margins keep it taking 40dp of the row
            minWidth = (48 * dp).toInt()
            minHeight = (48 * dp).toInt()
            val ripple = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
            setBackgroundResource(ripple.resourceId)
            fun describe() { contentDescription = getString(if (label in openInfos) R.string.extras_info_hide else R.string.extras_info_show) }
            describe()
            setOnClickListener {
                val show = label !in openInfos
                if (show) openInfos += label else openInfos -= label
                hints.forEach { it.expandVisible(show) }
                describe()
            }
            val inset = (-4 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(inset, inset, inset, inset) }
        }
    }

    /**
     * Marks a choice row's value as set away from its default, so its card's summary names it.
     * Every such row recreates the screen or re-runs populate() when it changes, so this stays right.
     */
    private fun TextView.custom(isCustom: Boolean) { (parent as View).setTag(R.id.extras_row_custom, isCustom) }

    /** Opens the explanations of the row labelled [label] at once (landing there from the search). */
    private fun showInfoNow(@StringRes label: Int) {
        val row = rowFor(label) ?: return
        @Suppress("UNCHECKED_CAST")
        val hints = row.getTag(R.id.extras_row_info) as? List<TextView> ?: return
        openInfos += label
        hints.forEach { it.showNow(true) }
        (row as? ViewGroup)?.getChildAt(1)?.contentDescription = getString(R.string.extras_info_hide)
    }

    /** A line that's always shown: a status ("Not supported on this phone"), not an explanation. */
    fun addNote(section: LinearLayout, @StringRes text: Int): TextView =
        hintView(text).also { section.addView(it, hintParams()) }

    private fun hintView(@StringRes text: Int) = TextView(requireContext(), null, 0, R.style.ExtrasRowHint).apply { setText(text) }

    // Layout margins in a style aren't applied to views created in code
    private fun hintParams(): LinearLayout.LayoutParams {
        val side = (8 * resources.displayMetrics.density).toInt()
        return LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(side, side, side, side) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** The cards, top to bottom. */
        val SECTIONS = listOf(
            R.string.extras_section_home,
            R.string.extras_section_notifications,
            R.string.extras_section_sublist,
            R.string.extras_section_search,
            R.string.extras_section_applist,
            R.string.extras_section_look,
            R.string.extras_section_wallpaper,
            R.string.extras_section_privacy,
            R.string.extras_section_backup,
        )
    }
}
