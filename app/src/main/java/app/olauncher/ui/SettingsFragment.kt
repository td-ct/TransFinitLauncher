package app.olauncher.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.navigation.fragment.findNavController
import app.olauncher.BuildConfig
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogTextSizeBinding
import app.olauncher.databinding.DialogWallpaperKeywordBinding
import app.olauncher.databinding.FragmentSettingsBinding
import app.olauncher.helper.AiMenuHelper
import app.olauncher.helper.AiPending
import app.olauncher.helper.AlarmLocationCatalog
import app.olauncher.helper.AppLog
import app.olauncher.helper.ImportPending
import app.olauncher.helper.DepartureAlarmClient
import app.olauncher.helper.PublicDomainWallpaper
import app.olauncher.helper.invalidateWallpaperRotations
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.copyToClipboard
import app.olauncher.helper.dpToPx
import app.olauncher.helper.menuTextColor
import app.olauncher.helper.applyTextStyleRecursively
import app.olauncher.helper.createDialog
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isDarkThemeOn
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isOlauncherDefault
import app.olauncher.helper.isTablet
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openUrl
import app.olauncher.helper.rateApp
import app.olauncher.helper.setPlainWallpaper
import app.olauncher.helper.shareApp
import app.olauncher.helper.OlDialog
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.showToast
import app.olauncher.helper.SettingsBackup
import app.olauncher.helper.TextOutlineChoice
import app.olauncher.helper.textColorLabelRes
import app.olauncher.helper.textColorChoices
import app.olauncher.helper.textOutlineLabelRes
import app.olauncher.helper.textOutlineChoices
import app.olauncher.helper.textStyle
import app.olauncher.helper.uninstall
import app.olauncher.helper.wallpaperFrame
import app.olauncher.helper.wallpaperFrames
import app.olauncher.listener.DeviceAdmin

class SettingsFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    companion object {
        private const val CUSTOM_COLOR_ID = 1000
        private const val REQUEST_PICK_BACKUP = 4711
    }

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var componentName: ComponentName

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private var dialog: OlDialog? = null
    private var pickedColor = 0
    private var colorPreview: View? = null
    private var aiResultField: android.widget.EditText? = null
    private var colorHex: TextView? = null

    private fun writeToDownloads(fileName: String, bytes: ByteArray, mime: String): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = requireContext().contentResolver.insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: return false
                requireContext().contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                requireContext().contentResolver.update(uri, values, null, null)
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                val file = java.io.File(dir, fileName)
                java.io.FileOutputStream(file).use { it.write(bytes) }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.log("Export", "downloads FAIL ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.appVersion?.text = "v" + BuildConfig.VERSION_NAME.removePrefix("v") +
            " (" + BuildConfig.VERSION_CODE + ")"
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")
        viewModel.isOlauncherDefault()

        deviceManager = requireContext().getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(requireContext(), DeviceAdmin::class.java)
        checkAdminPermission()

        populateLanguageText()
        populateKeyboardText()
        populateScreenTimeOnOff()
        populateLockSettings()
        // Home button for recents feature disabled
        // populateHomeButtonRecents()
        populateWallpaperText()
        populateAppThemeText()
        populateTextSize()
        populateTextStyle()
        populateBoldFont()
        populateAlignment()
        populateStatusBar()
        populateDateTime()
        populateSwipeApps()
        populateActionHints()
        initClickListeners()
        initObservers()
        applyTextStyle()
    }

    override fun onResume() {
        AiPending.text?.let { t ->
            AiPending.text = null
            aiResultField?.setText(t)
            AppLog.log("AI", "result field filled from file chars=${t.length}")
        }
        ImportPending.uri?.let { pending ->
            ImportPending.uri = null
            AppLog.log("Import", "resumed with pending uri=$pending")
            confirmImport(pending)
        }
        super.onResume()
        checkAdminPermission()
        populateLockSettings()
        applyTextStyle()
    }

    private fun applyTextStyle() {
        val spec = prefs.textStyle(requireContext())
        binding.scrollLayout.applyTextStyleRecursively(spec)
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.olauncherHiddenApps -> showHiddenApps()
            R.id.screenTimeOnOff -> viewModel.showDialog.postValue(Constants.Dialog.DIGITAL_WELLBEING)
            R.id.appInfo -> openAppInfo(requireContext(), Process.myUserHandle(), BuildConfig.APPLICATION_ID)
            R.id.setLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.exportSettings -> exportSettingsNow()
            R.id.importSettings -> showImportSourceMenu(view)
            R.id.toggleLock -> toggleLockMode()
            // Home button for recents feature disabled
            // R.id.homeButtonRecents -> toggleHomeButtonRecents()
            R.id.appLanguageLayout -> showLanguageMenu(view)
            R.id.autoShowKeyboard -> toggleKeyboardText()
            R.id.dailyWallpaperUrl -> requireContext().openUrl(prefs.dailyWallpaperUrl)
            R.id.dailyWallpaper -> toggleDailyWallpaperUpdate()
            R.id.wallpaperSourceLayout -> showWallpaperSourceMenu(view)
            R.id.wallpaperCategoryLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperCategoryMenu(view)
            R.id.wallpaperKeywordLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperKeywordDialog()
            R.id.wallpaperIntervalLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperIntervalMenu(view)
            R.id.wallpaperBrightnessLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperBrightnessMenu(view)
            R.id.wallpaperBrightnessAttemptsLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperBrightnessNumberDialog(R.string.wallpaper_brightness_attempts, prefs.wallpaperBrightnessAttempts) { updateWallpaperBrightnessAttempts(it) }
            R.id.wallpaperBrightnessThresholdLayout -> if (PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) showWallpaperBrightnessNumberDialog(R.string.wallpaper_brightness_threshold, prefs.wallpaperBrightnessThreshold) { updateWallpaperBrightnessThreshold(it) }
            R.id.alarmHorizonLayout -> showAlarmHorizonDialog()
            R.id.alarmSearchLocationLayout -> showAlarmSearchLocationDialog()
            R.id.routingLogHeader -> shareRoutingLog()
            R.id.appLogExport -> exportAppLog()
            R.id.wallpaperFrameLayout -> showWallpaperFrameMenu(view)
            R.id.textColorLayout -> showTextColorMenu(view)
            R.id.textOutlineLayout -> showTextOutlineMenu(view)
            R.id.alignment -> showAlignmentMenu(view)
            R.id.statusBar -> toggleStatusBar()
            R.id.dateTime -> showDateTimeMenu(view)
            R.id.appThemeText -> showAppThemeMenu(view, showSystem = false)
            R.id.textSizeValue -> showTextSizeDialog()
            R.id.boldFont -> toggleBoldFont()

            R.id.swipeLeftApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_LEFT_APP)
            R.id.swipeRightApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_RIGHT_APP)

            R.id.setDefaultLauncherLink -> openDefaultLauncherSettings()
            R.id.uninstallApp -> confirmUninstall()
            R.id.externalAi -> showExternalAiDialog()
            R.id.aboutOlauncher -> {
                prefs.aboutClicked = true
                requireContext().openUrl(Constants.URL_ABOUT_OLAUNCHER)
            }

            R.id.share -> requireActivity().shareApp()
            R.id.rate -> {
                prefs.rateClicked = true
                requireActivity().rateApp()
            }

            R.id.twitter -> requireContext().openUrl(Constants.URL_TWITTER_TANUJ)
            R.id.github -> requireContext().openUrl(Constants.URL_OLAUNCHER_GITHUB)
            R.id.privacy -> requireContext().openUrl(Constants.URL_OLAUNCHER_PRIVACY)
            R.id.footer -> requireContext().openUrl(Constants.URL_PIXCAELIUM)
            R.id.legalSpinoffSite -> requireContext().openUrl(Constants.URL_PIXCAELIUM)
            R.id.licenseGpl -> requireContext().openUrl(Constants.URL_GPL3)
            R.id.licenseReadme -> requireContext().openUrl(Constants.URL_OLAUNCHER_README)
            R.id.legalSpinoffDataSafety -> showDataSafety()
        }
    }

    private fun openDefaultLauncherSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            } catch (e2: Exception) {
                requireContext().showToast(R.string.backup_failed)
            }
        }
    }

    private fun confirmUninstall() {
        // extra dialog: ask about exporting first, independent of the uninstall action
        requireContext().createDialog(
            title = R.string.uninstall_app,
            message = R.string.uninstall_export_question,
            action = R.string.okay,
            neutral = R.string.no,
            onAction = {
                exportSettingsNow()
                launchUninstall()
            },
            onNeutral = { launchUninstall() },
        ).showRespectingStatusBar()
    }

    private fun launchUninstall() {
        requireContext().uninstall(requireContext().packageName)
    }

    private fun showExternalAiDialog() {
        val dialog = requireContext().createDialog(
            title = R.string.external_ai,
            action = R.string.external_ai_apply,
            content = { container ->
                android.widget.LinearLayout(container.context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    // rounded info box
                    addView(android.widget.FrameLayout(context).apply {
                        val bg = android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = 12.dpToPx().toFloat()
                            setStroke(2.dpToPx(), context.menuTextColor(prefs.textStyle(context)))
                        }
                        background = bg
                        setPadding(16.dpToPx(), 12.dpToPx(), 16.dpToPx(), 12.dpToPx())
                        addView(android.widget.TextView(context).apply {
                            setText(R.string.external_ai_info)
                            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.text_small))
                        })
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_copy_1)
                        setPadding(12.dpToPx(), 12.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            val prompt = AiMenuHelper.buildPrompt(requireContext(), appFilter = { it.first().uppercaseChar() <= 'M' })
                            AppLog.log("AI", "prompt part1 chars=${prompt.length}")
                            requireContext().copyToClipboard(prompt)
                            requireContext().showToast(R.string.copied_to_clipboard)
                        }
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_copy_2)
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            val prompt = AiMenuHelper.buildPrompt(requireContext(), appFilter = { it.first().uppercaseChar() > 'M' })
                            AppLog.log("AI", "prompt part2 chars=${prompt.length}")
                            requireContext().copyToClipboard(prompt)
                            requireContext().showToast(R.string.copied_to_clipboard)
                        }
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_copy_menu)
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            val menu = AiMenuHelper.currentMenuText(prefs)
                            val prompt = AiMenuHelper.buildPrompt(requireContext(), includeMenu = true, menuText = menu)
                            AppLog.log("AI", "prompt+menu chars=${prompt.length}")
                            requireContext().copyToClipboard(prompt)
                            requireContext().showToast(R.string.copied_to_clipboard)
                        }
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_share)
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            val prompt = AiMenuHelper.buildPrompt(requireContext())
                            AppLog.log("AI", "prompt full chars=${prompt.length}")
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, prompt)
                            }
                            startActivity(Intent.createChooser(send, getString(R.string.external_ai)))
                        }
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_export_file)
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            try {
                                val prompt = AiMenuHelper.buildPrompt(requireContext())
                                AppLog.log("AI", "prompt full chars=${prompt.length}")
                                val stamp = java.text.SimpleDateFormat("yyyyMMddHHmm", java.util.Locale.US).format(java.util.Date())
                                val name = "$stamp-TransFinitLauncher-AI-Prompt.txt"
                                if (writeToDownloads(name, prompt.toByteArray(), "text/plain")) {
                                    requireContext().showToast("Exportiert: $name (${prompt.length} Zeichen, Downloads)")
                                } else {
                                    requireContext().showToast(R.string.backup_failed)
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                                AppLog.log("AI", "export FAIL ${e.javaClass.simpleName}: ${e.message}")
                                requireContext().showToast(R.string.backup_failed)
                            }
                        }
                    })
                    addView(android.widget.TextView(context).apply {
                        setText(R.string.external_ai_load_file)
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            try {
                                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "text/plain"
                                }
                                @Suppress("DEPRECATION")
                                startActivityForResult(intent, 4712)
                            } catch (e: Exception) {
                                e.printStackTrace()
                                requireContext().showToast(R.string.backup_failed)
                            }
                        }
                    })
                    aiResultField = android.widget.EditText(context).apply {
                        hint = getString(R.string.external_ai_result_hint)
                        minLines = 6
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    }
                    addView(aiResultField)
                }
            },
            onAction = {
                val text = aiResultField?.text?.toString().orEmpty()
                if (text.isBlank()) return@createDialog
                val tiles = AiMenuHelper.parseResult(requireContext(), text)
                for (i in 1..Constants.MAX_HOME_SLOTS) {
                    prefs.setSlotTile(i, tiles.getOrNull(i - 1) ?: app.olauncher.data.HomeTile.Empty)
                }
                requireContext().showToast(R.string.external_ai_applied)
            },
        )
        dialog.showRespectingStatusBar()
    }

    private fun shareRoutingLog() {
        val log = synchronized(DepartureAlarmClient.requestLog) { DepartureAlarmClient.requestLog.toList() }
        if (log.isEmpty()) {
            requireContext().showToast(getString(R.string.alarm_empty))
            return
        }
        val text = log.joinToString("\n\n")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.routing_log))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.routing_log_share)))
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.alignment -> {
                prefs.appLabelAlignment = when (prefs.homeAlignment) {
                    Gravity.START -> Gravity.END
                    Gravity.END -> Gravity.START
                    else -> prefs.homeAlignment
                }
                findNavController().navigate(R.id.action_settingsFragment_to_appListFragment)
                requireContext().showToast(getString(R.string.alignment_changed))
            }

            R.id.dailyWallpaper -> removeWallpaper()
            R.id.appThemeText -> showAppThemeMenu(view, showSystem = true)
            R.id.swipeLeftApp -> toggleSwipeLeft()
            R.id.swipeRightApp -> toggleSwipeRight()
            R.id.toggleLock -> if (deviceManager.isAdminActive(componentName))
                removeActiveAdmin(getString(R.string.admin_permission_removed))
        }
        return true
    }

    private fun initClickListeners() {
        binding.olauncherHiddenApps.setOnClickListener(this)
        binding.appInfo.setOnClickListener(this)
        binding.setLauncher.setOnClickListener(this)
        binding.exportSettings.setOnClickListener(this)
        binding.importSettings.setOnClickListener(this)
        binding.aboutOlauncher.setOnClickListener(this)
        binding.setDefaultLauncherLink?.setOnClickListener(this)
        binding.uninstallApp?.setOnClickListener(this)
        binding.externalAi?.setOnClickListener(this)
        binding.legalSpinoffSite.setOnClickListener(this)
        binding.licenseGpl.setOnClickListener(this)
        binding.licenseReadme.setOnClickListener(this)
        binding.legalSpinoffDataSafety.setOnClickListener(this)
        binding.appLanguageLayout?.setOnClickListener(this)
        binding.autoShowKeyboard.setOnClickListener(this)
        binding.toggleLock.setOnClickListener(this)
        // Home button for recents feature disabled
        // binding.homeButtonRecents.setOnClickListener(this)
        binding.screenTimeOnOff.setOnClickListener(this)
        binding.dailyWallpaperUrl.setOnClickListener(this)
        binding.dailyWallpaper.setOnClickListener(this)
        binding.wallpaperSourceLayout.setOnClickListener(this)
        binding.wallpaperCategoryLayout.setOnClickListener(this)
        binding.wallpaperKeywordLayout.setOnClickListener(this)
        binding.routingLogHeader?.setOnClickListener(this)
        binding.appLogExport?.setOnClickListener(this)
        binding.routingLogHeader?.setOnLongClickListener {
            val log = synchronized(DepartureAlarmClient.requestLog) { DepartureAlarmClient.requestLog.toList() }
            if (log.isEmpty()) {
                requireContext().showToast(getString(R.string.alarm_empty))
            } else {
                requireContext().copyToClipboard(log.joinToString("\n"))
                requireContext().showToast(R.string.copied_to_clipboard)
            }
            true
        }
        binding.appLogExport?.setOnLongClickListener {
            val text = AppLog.snapshot()
            if (text.isBlank()) {
                requireContext().showToast(getString(R.string.alarm_empty))
            } else {
                requireContext().copyToClipboard(text)
                requireContext().showToast(R.string.copied_to_clipboard)
            }
            true
        }
        binding.wallpaperIntervalLayout.setOnClickListener(this)
        binding.wallpaperBrightnessLayout?.setOnClickListener(this)
        binding.wallpaperBrightnessAttemptsLayout?.setOnClickListener(this)
        binding.wallpaperBrightnessThresholdLayout?.setOnClickListener(this)
        binding.alarmHorizonLayout?.setOnClickListener(this)
        binding.alarmSearchLocationLayout?.setOnClickListener(this)
        binding.wallpaperFrameLayout.setOnClickListener(this)
        binding.textColorLayout.setOnClickListener(this)
        binding.textOutlineLayout.setOnClickListener(this)
        binding.alignment.setOnClickListener(this)
        binding.statusBar.setOnClickListener(this)
        binding.dateTime.setOnClickListener(this)
        binding.swipeLeftApp.setOnClickListener(this)
        binding.swipeRightApp.setOnClickListener(this)
        binding.appThemeText.setOnClickListener(this)
        binding.textSizeValue.setOnClickListener(this)
        binding.boldFont.setOnClickListener(this)

        binding.share.setOnClickListener(this)
        binding.rate.setOnClickListener(this)
        binding.twitter.setOnClickListener(this)
        binding.github.setOnClickListener(this)
        binding.privacy.setOnClickListener(this)
        binding.footer.setOnClickListener(this)

        binding.dailyWallpaper.setOnLongClickListener(this)
        binding.alignment.setOnLongClickListener(this)
        binding.appThemeText.setOnLongClickListener(this)
        binding.swipeLeftApp.setOnLongClickListener(this)
        binding.swipeRightApp.setOnLongClickListener(this)
        binding.toggleLock.setOnLongClickListener(this)
    }

    private fun initObservers() {
        prefs.firstSettingsOpen = false
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner) {
            if (it) {
                binding.setLauncher.text = getString(R.string.change_default_launcher)
                prefs.toShowHintCounter += 1
            }
        }
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            populateAlignment()
        }
        viewModel.updateSwipeApps.observe(viewLifecycleOwner) {
            populateSwipeApps()
        }
    }

    // Popup menus

    private fun showDateTimeMenu(anchor: View) {
        anchor.showPopupMenu(R.menu.date_time) { item ->
            when (item.itemId) {
                R.id.dateTimeOn -> toggleDateTime(Constants.DateTime.ON)
                R.id.dateTimeOff -> toggleDateTime(Constants.DateTime.OFF)
                R.id.dateOnly -> toggleDateTime(Constants.DateTime.DATE_ONLY)
            }
        }
    }

    private fun showAlignmentMenu(anchor: View) {
        anchor.showPopupMenu(
            R.menu.alignment,
            configure = { menu ->
                menu.findItem(R.id.alignmentBottom).setTitle(
                    if (prefs.homeBottomAlignment) R.string.bottom_on else R.string.bottom_off
                )
            }
        ) { item ->
            when (item.itemId) {
                R.id.alignmentLeft -> viewModel.updateHomeAlignment(Gravity.START)
                R.id.alignmentCenter -> viewModel.updateHomeAlignment(Gravity.CENTER)
                R.id.alignmentRight -> viewModel.updateHomeAlignment(Gravity.END)
                R.id.alignmentBottom -> updateHomeBottomAlignment()
            }
        }
    }

    // "System" stays hidden unless the row is long pressed
    private fun showAppThemeMenu(anchor: View, showSystem: Boolean) {
        anchor.showPopupMenu(
            R.menu.app_theme,
            configure = { menu -> menu.findItem(R.id.themeSystem).isVisible = showSystem }
        ) { item ->
            when (item.itemId) {
                R.id.themeLight -> updateTheme(AppCompatDelegate.MODE_NIGHT_NO)
                R.id.themeDark -> updateTheme(AppCompatDelegate.MODE_NIGHT_YES)
                R.id.themeSystem -> updateTheme(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }
    }

    private val pickWallpaperImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            try {
                requireContext().contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (ignored: Exception) {
            }
            prefs.wallpaperCustomUri = uri.toString()
            populateWallpaperText()
            viewModel.rotateWallpaperNow()
        }

    private fun showWallpaperSourceMenu(anchor: View) {
        val sources = listOf(
            Constants.WALLPAPER_SOURCE_NONE,
            Constants.WALLPAPER_SOURCE_OPENVERSE,
            Constants.WALLPAPER_SOURCE_MET,
            Constants.WALLPAPER_SOURCE_COLOR,
            Constants.WALLPAPER_SOURCE_CUSTOM,
        )
        anchor.showPopupMenu(
            configure = { menu ->
                sources.forEachIndexed { index, source ->
                    menu.add(Menu.NONE, index, index, getString(PublicDomainWallpaper.sourceLabel(source)))
                }
            }
        ) { item ->
            when (sources[item.itemId]) {
                Constants.WALLPAPER_SOURCE_COLOR -> {
                    updateWallpaperSource(Constants.WALLPAPER_SOURCE_COLOR)
                    showCustomColorDialog(prefs.wallpaperColor) { color ->
                        prefs.wallpaperColor = color
                        viewModel.rotateWallpaperNow()
                    }
                }
                Constants.WALLPAPER_SOURCE_CUSTOM -> {
                    updateWallpaperSource(Constants.WALLPAPER_SOURCE_CUSTOM)
                    pickWallpaperImage.launch("image/*")
                }
                else -> updateWallpaperSource(sources[item.itemId])
            }
        }
    }

    private fun showWallpaperBrightnessMenu(anchor: View) {
        val modes = listOf(
            Constants.WALLPAPER_BRIGHTNESS_ANY,
            Constants.WALLPAPER_BRIGHTNESS_LIGHT,
            Constants.WALLPAPER_BRIGHTNESS_DARK,
        )
        anchor.showPopupMenu(
            configure = { menu ->
                modes.forEachIndexed { index, mode ->
                    menu.add(Menu.NONE, index, index, getString(PublicDomainWallpaper.brightnessLabel(mode)))
                }
            }
        ) { item -> updateWallpaperBrightness(modes[item.itemId]) }
    }

    private fun showWallpaperBrightnessNumberDialog(title: Int, current: Int, onSet: (Int) -> Unit) {
        var input: EditText? = null
        val dialog = requireContext().createDialog(
            title = title,
            action = R.string.okay,
            content = { container ->
                val view = layoutInflater.inflate(R.layout.dialog_group_name, container, false)
                input = view.findViewById<EditText>(R.id.groupNameInput).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setText(current.toString())
                    setSelection(length())
                }
                view
            },
        )
        dialog.setOnDismissListener {
            val value = input?.text?.toString()?.toIntOrNull() ?: return@setOnDismissListener
            onSet(value)
        }
        showDialog(dialog)
    }

    private fun updateWallpaperBrightness(mode: String) {
        if (prefs.wallpaperBrightness == mode) return
        prefs.wallpaperBrightness = mode
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun updateWallpaperBrightnessAttempts(value: Int) {
        if (prefs.wallpaperBrightnessAttempts == value.coerceIn(1, 20)) return
        prefs.wallpaperBrightnessAttempts = value
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun updateWallpaperBrightnessThreshold(value: Int) {
        if (prefs.wallpaperBrightnessThreshold == value.coerceIn(0, 255)) return
        prefs.wallpaperBrightnessThreshold = value
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun showWallpaperCategoryMenu(anchor: View) {
        val categories = PublicDomainWallpaper.categoriesFor(prefs.wallpaperSource)
        if (categories.isEmpty()) return
        anchor.showPopupMenu(
            configure = { menu ->
                categories.forEachIndexed { index, category ->
                    menu.add(Menu.NONE, index, index, getString(category.label))
                }
            }
        ) { item -> updateWallpaperCategory(categories[item.itemId].id) }
    }

    private fun showWallpaperFrameMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                wallpaperFrames.forEachIndexed { index, frame ->
                    menu.add(Menu.NONE, index, index, getString(frame.label))
                }
            }
        ) { item -> updateWallpaperFrame(wallpaperFrames[item.itemId].color) }
    }

    private fun showWallpaperIntervalMenu(anchor: View) {
        val intervals = Constants.WALLPAPER_INTERVALS_MINUTES
        anchor.showPopupMenu(
            configure = { menu ->
                intervals.forEachIndexed { index, minutes ->
                    menu.add(Menu.NONE, index, index, intervalLabel(minutes))
                }
            }
        ) { item -> updateWallpaperInterval(intervals[item.itemId]) }
    }

    // Dialogs

    private fun showDialog(newDialog: OlDialog) {
        dialog?.dismiss()
        dialog = newDialog
        newDialog.showRespectingStatusBar()
    }

    private fun showTextSizeDialog() {
        var stepper: DialogTextSizeBinding? = null
        val dialog = requireContext().createDialog(R.string.text_size, R.string.okay) { container ->
            DialogTextSizeBinding.inflate(layoutInflater, container, false).also { stepper = it }.root
        }
        stepper?.apply {
            textSizeCurrent.text = formatScale(pendingOrCurrentTextSizeScale())
            textSizeMinus.setOnClickListener { adjustTextSizePreview(-0.1f, this) }
            textSizePlus.setOnClickListener { adjustTextSizePreview(0.1f, this) }
        }
        dialog.setOnDismissListener { applyTextSizeScale() }
        showDialog(dialog)
    }

    private fun showWallpaperKeywordDialog() {
        var input: DialogWallpaperKeywordBinding? = null
        val previousKeyword = prefs.wallpaperKeyword
        val dialog = requireContext().createDialog(
            R.string.wallpaper_keyword,
            R.string.okay,
            message = R.string.wallpaper_keyword_message,
        ) { container ->
            DialogWallpaperKeywordBinding.inflate(layoutInflater, container, false)
                .also { input = it }.root
        }
        input?.wallpaperKeywordInput?.apply {
            setText(previousKeyword)
            setSelection(length())
        }
        dialog.setOnDismissListener {
            val keyword = input?.wallpaperKeywordInput?.text?.toString()?.trim().orEmpty()
            if (keyword != previousKeyword) {
                prefs.wallpaperKeyword = keyword
                populateWallpaperText()
                updateWallpaperWorker()
            }
        }
        showDialog(dialog)
    }

    private fun toggleSwipeLeft() {
        prefs.swipeLeftEnabled = !prefs.swipeLeftEnabled
        if (prefs.swipeLeftEnabled) {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_left_app_enabled))
        } else {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_left_app_disabled))
        }
    }

    private fun toggleSwipeRight() {
        prefs.swipeRightEnabled = !prefs.swipeRightEnabled
        if (prefs.swipeRightEnabled) {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_right_app_enabled))
        } else {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_right_app_disabled))
        }
    }

    private fun toggleStatusBar() {
        prefs.showStatusBar = !prefs.showStatusBar
        populateStatusBar()
    }

    private fun populateStatusBar() {
        if (prefs.showStatusBar) {
            requireActivity().window.showStatusBar()
            binding.statusBar.text = getString(R.string.on)
        } else {
            requireActivity().window.hideStatusBar()
            binding.statusBar.text = getString(R.string.off)
        }
    }

    private fun toggleDateTime(selected: Int) {
        prefs.dateTimeVisibility = selected
        populateDateTime()
        viewModel.toggleDateTime()
    }

    private fun populateDateTime() {
        binding.dateTime.text = getString(
            when (prefs.dateTimeVisibility) {
                Constants.DateTime.DATE_ONLY -> R.string.date
                Constants.DateTime.ON -> R.string.on
                else -> R.string.off
            }
        )
    }

    private fun showHiddenApps() {
        if (prefs.hiddenApps.isEmpty()) {
            requireContext().showToast(getString(R.string.no_hidden_apps))
            return
        }
        viewModel.getHiddenApps()
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to Constants.FLAG_HIDDEN_APPS)
        )
    }

    private fun checkAdminPermission() {
        prefs.lockModeOn = deviceManager.isAdminActive(componentName)
    }

    private fun toggleLockMode() {
        if (deviceManager.isAdminActive(componentName)) {
            removeActiveAdmin(getString(R.string.admin_permission_removed))
            prefs.lockModeOn = false
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
            intent.putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                getString(R.string.admin_permission_message)
            )
            requireActivity().startActivityForResult(intent, Constants.REQUEST_CODE_ENABLE_ADMIN)
        }
        populateLockSettings()
    }

    private fun removeActiveAdmin(toastMessage: String? = null) {
        try {
            deviceManager.removeActiveAdmin(componentName) // for backward compatibility
            requireContext().showToast(toastMessage)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun removeWallpaper() {
        if (requireContext().isEinkDisplay()) {
            prefs.appTheme = AppCompatDelegate.MODE_NIGHT_NO
            setPlainWallpaper(requireContext(), android.R.color.white)
        } else {
            prefs.appTheme = AppCompatDelegate.MODE_NIGHT_YES
            setPlainWallpaper(requireContext(), android.R.color.black)
        }
        prefs.dailyWallpaper = false
        populateWallpaperText()
        viewModel.cancelWallpaperWorker()
    }

    private fun toggleDailyWallpaperUpdate() {
        if (!prefs.dailyWallpaper && prefs.wallpaperSource == Constants.WALLPAPER_SOURCE_NONE) {
            populateWallpaperText()
            viewModel.cancelWallpaperWorker()
            viewModel.rotateWallpaperNow()
            return
        }
        prefs.dailyWallpaper = !prefs.dailyWallpaper
        populateWallpaperText()
        if (prefs.dailyWallpaper) {
            viewModel.setWallpaperWorker()
            viewModel.rotateWallpaperNow()
            showWallpaperToasts()
        } else viewModel.cancelWallpaperWorker()
    }

    private fun showWallpaperToasts() {
        requireContext().showToast(getString(R.string.your_wallpaper_will_update_shortly))
    }

    private var pendingTextSizeScale: Float = -1f

    private fun pendingOrCurrentTextSizeScale(): Float =
        if (pendingTextSizeScale > 0) pendingTextSizeScale else prefs.textSizeScale

    private fun formatScale(scale: Float): String = String.format("%.1f", scale)

    private fun adjustTextSizePreview(delta: Float, dialogBinding: DialogTextSizeBinding) {
        val maxScale = if (isTablet(requireContext())) 2.0f else 1.5f
        val current = pendingOrCurrentTextSizeScale()
        val newScale = Math.round((current + delta) * 10f) / 10f
        val clamped = newScale.coerceIn(0.5f, maxScale)
        if (clamped == current) return
        pendingTextSizeScale = clamped
        val formatted = formatScale(clamped)
        binding.textSizeValue.text = formatted
        dialogBinding.textSizeCurrent.text = formatted
    }

    private fun applyTextSizeScale() {
        if (pendingTextSizeScale < 0 || prefs.textSizeScale == pendingTextSizeScale) {
            pendingTextSizeScale = -1f
            return
        }
        prefs.textSizeScale = pendingTextSizeScale
        pendingTextSizeScale = -1f
        val activity = activity ?: return
        if (activity.isChangingConfigurations.not())
            activity.recreate()
    }

    private fun toggleKeyboardText() {
        if (prefs.autoShowKeyboard && prefs.keyboardMessageShown.not()) {
            viewModel.showDialog.postValue(Constants.Dialog.KEYBOARD)
            prefs.keyboardMessageShown = true
        } else {
            prefs.autoShowKeyboard = !prefs.autoShowKeyboard
            populateKeyboardText()
        }
    }

    private fun updateTheme(appTheme: Int) {
        if (AppCompatDelegate.getDefaultNightMode() == appTheme) return
        if (prefs.dailyWallpaper) applyTheme(appTheme)
        else showThemeWallpaperDialog(appTheme)
    }

    private fun applyTheme(appTheme: Int) {
        prefs.appTheme = appTheme
        populateAppThemeText(appTheme)
        setAppTheme(appTheme)
    }

    // Daily wallpaper off: keep the user's own wallpaper, or switch to a plain one matching the theme.
    // Closing the dialog (X or back) cancels the theme change.
    private fun showThemeWallpaperDialog(appTheme: Int) {
        val dark = when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> Resources.getSystem().configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val color = if (dark) android.R.color.black else android.R.color.white
        showDialog(
            requireContext().createDialog(
                title = R.string.wallpaper,
                action = if (dark) R.string.black else R.string.white,
                message = R.string.theme_wallpaper_message,
                neutral = R.string.keep_current,
                onNeutral = { applyTheme(appTheme) },
                onAction = {
                    setPlainWallpaper(requireContext(), color)
                    applyTheme(appTheme)
                },
            )
        )
    }

    private fun setAppTheme(theme: Int) {
        if (AppCompatDelegate.getDefaultNightMode() == theme) return
        if (prefs.dailyWallpaper) {
            setPlainWallpaper(theme)
            viewModel.setWallpaperWorker()
        }
        requireActivity().recreate()
    }

    private fun setPlainWallpaper(appTheme: Int) {
        when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> setPlainWallpaper(requireContext(), android.R.color.black)
            AppCompatDelegate.MODE_NIGHT_NO -> setPlainWallpaper(requireContext(), android.R.color.white)
            else -> {
                if (requireContext().isDarkThemeOn())
                    setPlainWallpaper(requireContext(), android.R.color.black)
                else setPlainWallpaper(requireContext(), android.R.color.white)
            }
        }
    }

    private fun populateAppThemeText(appTheme: Int = prefs.appTheme) {
        when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> binding.appThemeText.text = getString(R.string.dark)
            AppCompatDelegate.MODE_NIGHT_NO -> binding.appThemeText.text = getString(R.string.light)
            else -> binding.appThemeText.text = getString(R.string.system_default)
        }
    }

    private fun populateTextSize() {
        binding.textSizeValue.text = formatScale(prefs.textSizeScale)
    }

    private fun populateTextStyle() {
        binding.textColor.text = getString(textColorLabelRes(prefs.textColor))
        binding.textOutline.text = getString(
            textOutlineLabelRes(prefs.textOutlineColor, prefs.textOutlineWidthDp)
        )
        applyTextStyle()
    }

    private fun showTextColorMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                textColorChoices.forEachIndexed { index, choice ->
                    menu.add(Menu.NONE, index, index, getString(choice.label))
                }
                menu.add(Menu.NONE, CUSTOM_COLOR_ID, textColorChoices.size, getString(R.string.custom_color))
            }
        ) { item ->
            if (item.itemId == CUSTOM_COLOR_ID)
                showCustomColorDialog(prefs.textColor.takeIf { it != Constants.TEXT_COLOR_AUTO }) {
                    updateTextColor(it)
                }
            else updateTextColor(textColorChoices[item.itemId].color)
        }
    }

    private fun showTextOutlineMenu(anchor: View) {
        anchor.showPopupMenu(
            configure = { menu ->
                textOutlineChoices.forEachIndexed { index, choice ->
                    menu.add(Menu.NONE, index, index, getString(choice.label))
                }
                menu.add(Menu.NONE, CUSTOM_COLOR_ID, textOutlineChoices.size, getString(R.string.custom_color))
            }
        ) { item ->
            if (item.itemId == CUSTOM_COLOR_ID) {
                val width = prefs.textOutlineWidthDp.takeIf { it > 0f } ?: 1.2f
                showCustomColorDialog(prefs.textOutlineColor.takeIf { it != Constants.TEXT_OUTLINE_OFF }) {
                    updateTextOutline(TextOutlineChoice(it, width, R.string.text_outline_custom))
                }
            } else updateTextOutline(textOutlineChoices[item.itemId])
        }
    }

    private fun showCustomColorDialog(initial: Int?, onPicked: (Int) -> Unit) {
        val start = initial ?: android.graphics.Color.WHITE
        pickedColor = start
        val dialog = requireContext().createDialog(
            title = R.string.custom_color,
            action = R.string.okay,
            content = { container ->
                val view = layoutInflater.inflate(R.layout.dialog_color_picker, container, false)
                colorPreview = view.findViewById(R.id.colorPreview)
                colorHex = view.findViewById(R.id.colorHex)
                val red = view.findViewById<SeekBar>(R.id.redSeek)
                val green = view.findViewById<SeekBar>(R.id.greenSeek)
                val blue = view.findViewById<SeekBar>(R.id.blueSeek)
                red.progress = android.graphics.Color.red(start)
                green.progress = android.graphics.Color.green(start)
                blue.progress = android.graphics.Color.blue(start)
                val update = {
                    pickedColor = android.graphics.Color.rgb(red.progress, green.progress, blue.progress)
                    colorPreview?.setBackgroundColor(pickedColor)
                    colorHex?.text = String.format("#%06X", 0xFFFFFF and pickedColor)
                }
                val listener = object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = update()
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                }
                red.setOnSeekBarChangeListener(listener)
                green.setOnSeekBarChangeListener(listener)
                blue.setOnSeekBarChangeListener(listener)
                update()
                view
            },
            onAction = { onPicked(pickedColor) },
        )
        showDialog(dialog)
    }

    private fun updateTextColor(color: Int) {
        if (prefs.textColor == color) return
        prefs.textColor = color
        populateTextStyle()
        viewModel.refreshHome(false)
    }

    private fun updateTextOutline(choice: TextOutlineChoice) {
        if (prefs.textOutlineColor == choice.color && prefs.textOutlineWidthDp == choice.widthDp)
            return
        prefs.textOutlineColor = choice.color
        prefs.textOutlineWidthDp = choice.widthDp
        populateTextStyle()
        viewModel.refreshHome(false)
    }

    private fun toggleBoldFont() {
        prefs.boldFont = !prefs.boldFont
        populateBoldFont()
        requireActivity().recreate()
    }

    private fun populateBoldFont() {
        binding.boldFont.text = getString(if (prefs.boldFont) R.string.on else R.string.off)
    }

    private fun populateScreenTimeOnOff() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (requireContext().appUsagePermissionGranted()) binding.screenTimeOnOff.text = getString(R.string.on)
            else binding.screenTimeOnOff.text = getString(R.string.off)
        } else binding.screenTimeLayout.visibility = View.GONE
    }

    private fun languageEntries(): List<Pair<String, String>> = listOf(
        "" to getString(R.string.system_default),
        "de" to "Deutsch",
        "en" to "English",
        "fr" to "Français",
        "es" to "Español",
        "zh-CN" to "中文",
        "hi" to "हिन्दी",
        "ar" to "العربية",
        "bn" to "বাংলা",
        "pt" to "Português",
        "ru" to "Русский",
        "id" to "Bahasa Indonesia",
        "ur" to "اردو",
        "pa" to "ਪੰਜਾਬੀ",
        "ja" to "日本語",
        "mr" to "मराठी",
        "te" to "తెలుగు",
        "ta" to "தமிழ்",
        "tr" to "Türkçe",
        "vi" to "Tiếng Việt",
        "ko" to "한국어",
    )

    private fun populateLanguageText() {
        val tag = prefs.appLanguage
        binding.appLanguage?.text = languageEntries().firstOrNull { it.first == tag }?.second
            ?: getString(R.string.system_default)
    }

    private fun showLanguageMenu(anchor: View) {
        val entries = languageEntries()
        anchor.showPopupMenu(
            configure = { menu ->
                entries.forEachIndexed { index, (tag, label) ->
                    menu.add(Menu.NONE, index, index, label)
                }
            },
        ) { item ->
            val tag = entries.getOrNull(item.itemId)?.first ?: return@showPopupMenu
            prefs.appLanguage = tag
            populateLanguageText()
            if (tag.isBlank())
                AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.getEmptyLocaleList())
            else
                AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(tag))
            activity?.recreate()
        }
    }

    private fun populateKeyboardText() {
        if (prefs.autoShowKeyboard) binding.autoShowKeyboard.text = getString(R.string.on)
        else binding.autoShowKeyboard.text = getString(R.string.off)
    }

    private fun populateWallpaperText() {
        if (prefs.dailyWallpaper) binding.dailyWallpaper.text = getString(R.string.on)
        else binding.dailyWallpaper.text = getString(R.string.off)

        binding.wallpaperSource.text = getString(PublicDomainWallpaper.sourceLabel(prefs.wallpaperSource))
        binding.wallpaperCategory.text = getString(
            PublicDomainWallpaper.categoryFor(prefs.wallpaperSource, prefs.wallpaperCategory).label
        )
        binding.wallpaperKeyword.text =
            prefs.wallpaperKeyword.ifBlank { getString(R.string.wallpaper_any) }
        refreshWallpaperResultCount()
        binding.wallpaperInterval.text = intervalLabel(prefs.wallpaperIntervalMinutes)
        binding.wallpaperBrightness?.text = getString(PublicDomainWallpaper.brightnessLabel(prefs.wallpaperBrightness))
        binding.wallpaperBrightnessAttempts?.text = prefs.wallpaperBrightnessAttempts.toString()
        binding.wallpaperBrightnessThreshold?.text = prefs.wallpaperBrightnessThreshold.toString()
        binding.alarmHorizon?.text = prefs.alarmHorizonMinutes.toString()
        binding.alarmHorizonLayout?.visibility = View.VISIBLE
        binding.alarmSearchLocation?.text = prefs.alarmSearchLocation.ifBlank {
            getString(R.string.alarm_search_location_off)
        }
        binding.wallpaperFrame.text = getString(wallpaperFrame(prefs.wallpaperFrame).label)

        binding.wallpaperCategoryLayout.visibility = View.VISIBLE
        binding.wallpaperKeywordLayout.visibility = View.VISIBLE
        binding.wallpaperIntervalLayout.visibility = View.VISIBLE
        binding.wallpaperFrameLayout.visibility = View.VISIBLE
        val publicDomain = PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)
        val dim = if (publicDomain) 1f else 0.4f
        binding.wallpaperCategoryLayout.alpha = dim
        binding.wallpaperKeywordLayout.alpha = dim
        binding.wallpaperIntervalLayout.alpha = dim
        binding.wallpaperResultCount?.alpha = dim
        binding.wallpaperBrightnessLayout?.alpha = dim
        binding.wallpaperBrightnessAttemptsLayout?.alpha = dim
        binding.wallpaperBrightnessThresholdLayout?.alpha = dim
    }

    private fun refreshWallpaperResultCount() {
        if (!PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) {
            binding.wallpaperResultCount?.text = ""
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val count = PublicDomainWallpaper.resultCount(
                prefs.wallpaperSource,
                prefs.wallpaperCategory,
                prefs.wallpaperKeyword,
            )
            if (!isAdded) return@launch
            binding.wallpaperResultCount?.text = if (count > 0)
                getString(R.string.wallpaper_result_count, count) else ""
        }
    }

    private fun showAlarmHorizonDialog() {
        var input: EditText? = null
        val dialog = requireContext().createDialog(
            title = R.string.alarm_horizon,
            action = R.string.okay,
            content = { container ->
                val view = layoutInflater.inflate(R.layout.dialog_group_name, container, false)
                input = view.findViewById<EditText>(R.id.groupNameInput).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setText(prefs.alarmHorizonMinutes.toString())
                    setSelection(length())
                }
                view
            },
            onAction = {
                val minutes = input?.text?.toString()?.toIntOrNull()
                if (minutes != null) {
                    prefs.alarmHorizonMinutes = minutes
                    binding.alarmHorizon?.text = prefs.alarmHorizonMinutes.toString()
                }
            },
        )
        dialog.showRespectingStatusBar()
        input?.showKeyboard()
    }

    private fun showAlarmSearchLocationDialog() {
        var input: EditText? = null
        val appContext = requireContext().applicationContext
        val dialog = requireContext().createDialog(
            title = R.string.alarm_search_location,
            action = R.string.okay,
            message = R.string.alarm_search_location_message,
            content = { container ->
                val view = layoutInflater.inflate(R.layout.dialog_group_name, container, false)
                input = view.findViewById<EditText>(R.id.groupNameInput).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setHint(R.string.alarm_search_location_hint)
                    setFilters(arrayOf(android.text.InputFilter.LengthFilter(5)))
                    setText(prefs.alarmSearchLocation)
                    setSelection(length())
                }
                view
            },
            onAction = {
                val location = input?.text?.toString()?.trim().orEmpty()
                prefs.alarmSearchLocation = location
                binding.alarmSearchLocation?.text = location.ifBlank {
                    getString(R.string.alarm_search_location_off)
                }
                if (location.isNotBlank()) {
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                        val found = AlarmLocationCatalog.resolve(appContext, location) != null
                        withContext(Dispatchers.Main) {
                            if (isAdded && prefs.alarmSearchLocation == location) {
                                requireContext().showToast(
                                    if (found) R.string.alarm_search_location_found
                                    else R.string.alarm_search_location_not_found
                                )
                            }
                        }
                    }
                }
            },
        )
        dialog.showRespectingStatusBar()
        input?.showKeyboard()
    }

    private fun intervalLabel(minutes: Int): String =
        if (minutes >= 60 && minutes % 60 == 0)
            resources.getQuantityString(R.plurals.wallpaper_interval_hours, minutes / 60, minutes / 60)
        else
            resources.getQuantityString(R.plurals.wallpaper_interval_minutes, minutes, minutes)

    private fun updateWallpaperSource(source: String) {
        if (source == Constants.WALLPAPER_SOURCE_NONE) {
            if (prefs.wallpaperSource == source && !prefs.dailyWallpaper) {
                viewModel.rotateWallpaperNow()
                return
            }
            prefs.wallpaperSource = source
            prefs.wallpaperCategory = PublicDomainWallpaper.ANY_CATEGORY
            populateWallpaperText()
            viewModel.cancelWallpaperWorker()
            viewModel.rotateWallpaperNow()
            return
        }
        if (prefs.wallpaperSource == source) return
        invalidateWallpaperRotations()
        prefs.wallpaperSource = source
        prefs.wallpaperCategory = PublicDomainWallpaper.ANY_CATEGORY
        prefs.dailyWallpaperUrl = ""
        prefs.setWallpaperInfo(null)
        prefs.lastWallpaperChange = 0L
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun updateWallpaperCategory(categoryId: String) {
        if (prefs.wallpaperCategory == categoryId) return
        prefs.wallpaperCategory = categoryId
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun updateWallpaperInterval(minutes: Int) {
        if (prefs.wallpaperIntervalMinutes == minutes) return
        prefs.wallpaperIntervalMinutes = minutes
        populateWallpaperText()
        updateWallpaperWorker()
    }

    private fun updateWallpaperFrame(frame: Int) {
        if (prefs.wallpaperFrame == frame) return
        prefs.wallpaperFrame = frame
        populateWallpaperText()
        viewModel.applyWallpaperFrameNow()
    }

    private fun updateWallpaperWorker() {
        if (prefs.dailyWallpaper) viewModel.setWallpaperWorker()
        viewModel.rotateWallpaperNow()
    }

    private fun updateHomeBottomAlignment() {
        if (viewModel.isOlauncherDefault.value != true) {
            requireContext().showToast(getString(R.string.please_set_olauncher_as_default_first), Toast.LENGTH_LONG)
            return
        }
        prefs.homeBottomAlignment = !prefs.homeBottomAlignment
        populateAlignment()
        viewModel.updateHomeAlignment(prefs.homeAlignment)
    }

    private fun populateAlignment() {
        when (prefs.homeAlignment) {
            Gravity.START -> binding.alignment.text = getString(R.string.left)
            Gravity.CENTER -> binding.alignment.text = getString(R.string.center)
            Gravity.END -> binding.alignment.text = getString(R.string.right)
        }
    }

    // Home button for recents feature disabled
    // private fun toggleHomeButtonRecents() {
    //     if (!prefs.homeButtonShowRecents && !isAccessServiceEnabled(requireContext())) {
    //         showAccessibilityDialog()
    //         return
    //     }
    //     prefs.homeButtonShowRecents = !prefs.homeButtonShowRecents
    //     populateHomeButtonRecents()
    // }

    // private fun populateHomeButtonRecents() {
    //     binding.homeButtonRecents.text = getString(
    //         if (prefs.homeButtonShowRecents && isAccessServiceEnabled(requireContext())) R.string.on
    //         else R.string.off
    //     )
    // }

    private fun populateLockSettings() {
        binding.toggleLock.text = getString(
            if (prefs.lockModeOn) R.string.on
            else R.string.off
        )
    }

    private fun populateSwipeApps() {
        binding.swipeLeftApp.text = prefs.appNameSwipeLeft
        binding.swipeRightApp.text = prefs.appNameSwipeRight
        if (!prefs.swipeLeftEnabled)
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
        if (!prefs.swipeRightEnabled)
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
    }

//    private fun populateDigitalWellbeing() {
//        binding.digitalWellbeing.isVisible = requireContext().isPackageInstalled(Constants.DIGITAL_WELLBEING_PACKAGE_NAME).not()
//                && requireContext().isPackageInstalled(Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME).not()
//                && prefs.hideDigitalWellbeing.not()
//    }

    private fun showAppListIfEnabled(flag: Int) {
        if ((flag == Constants.FLAG_SET_SWIPE_LEFT_APP) and !prefs.swipeLeftEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        if ((flag == Constants.FLAG_SET_SWIPE_RIGHT_APP) and !prefs.swipeRightEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        viewModel.getAppList(true)
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to flag)
        )
    }

    private fun defaultBackupFileName(): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMddHHmm", java.util.Locale.US).format(java.util.Date())
        return "$stamp-TransFinitLauncher-Settings.json"
    }


    private fun exportAppLog() {
        val stamp = java.text.SimpleDateFormat("yyyyMMddHHmm", java.util.Locale.US).format(java.util.Date())
        val name = "$stamp-TransFinitLauncher-Log.txt"
        try {
            val bytes = AppLog.snapshot().toByteArray()
            if (writeToDownloads(name, bytes, "text/plain")) {
                requireContext().showToast("Log exportiert: $name (${bytes.size} Bytes, Downloads)")
            } else {
                requireContext().showToast(R.string.backup_failed)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            requireContext().showToast(R.string.backup_failed)
        }
    }

    private fun exportSettingsNow() {
        try {
            val json = SettingsBackup.encode(prefs.exportEntries())
            val bytes = json.toByteArray()
            val name = defaultBackupFileName()
            AppLog.log("Export", "start json=${bytes.size}B name=$name")
            if (writeToDownloads(name, bytes, "application/json")) {
                requireContext().showToast("Exportiert: $name (${bytes.size} Bytes, Downloads)")
            } else {
                AppLog.log("Export", "downloads write failed")
                requireContext().showToast(R.string.backup_failed)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.log("Export", "FAIL ${e.javaClass.simpleName}: ${e.message}")
            requireContext().showToast(R.string.backup_failed)
        }
    }

    private val pickBackupFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        AppLog.log("Import", "file picked: $uri")
        uri?.let { confirmImport(it) }
    }

    @Suppress("DEPRECATION")
    private fun launchFilePicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
            startActivityForResult(intent, REQUEST_PICK_BACKUP)
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.log("Import", "startActivityForResult FAIL ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_BACKUP) {
            val uri = data?.data
            AppLog.log("Import", "onActivityResult resultCode=$resultCode uri=$uri")
            if (resultCode == android.app.Activity.RESULT_OK && uri != null) confirmImport(uri)
        }
    }

    private fun showImportSourceMenu(anchor: View) {
        val files = queryDownloadBackups()
        AppLog.log("Import", "import menu: ${files.size} files")
        val moreId = 9000
        anchor.showPopupMenu(
            configure = { menu ->
                files.forEachIndexed { index, f ->
                    menu.add(Menu.NONE, index, index, f.first)
                }
                menu.add(Menu.NONE, moreId, moreId, getString(R.string.more))
            }
        ) { item ->
            if (item.itemId == moreId) {
                launchFilePicker()
            } else {
                files.getOrNull(item.itemId)?.let { confirmImport(it.second) }
            }
        }
    }

    private fun queryDownloadBackups(): List<Pair<String, Uri>> {
        val out = mutableListOf<Pair<String, Uri>>()
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val proj = arrayOf(
                    android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME,
                    android.provider.MediaStore.Files.FileColumns._ID,
                )
                val sel = android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ? AND " +
                    android.provider.MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ?"
                val args = arrayOf("%TransFinitLauncher-Settings.json", "%Download%")
                requireContext().contentResolver.query(
                    android.provider.MediaStore.Files.getContentUri("external"),
                    proj, sel, args, android.provider.MediaStore.Files.FileColumns.DATE_ADDED + " DESC",
                )?.use { c ->
                    val nameIdx = c.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val idIdx = c.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns._ID)
                    while (c.moveToNext() && out.size < 30) {
                        val id = c.getLong(idIdx)
                        out.add(
                            c.getString(nameIdx) to
                                android.content.ContentUris.withAppendedId(
                                    android.provider.MediaStore.Files.getContentUri("external"), id,
                                )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.log("Import", "query downloads FAIL ${e.javaClass.simpleName}: ${e.message}")
        }
        // fallback: direct directory listing (works for files this app created; harmless if blocked)
        try {
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            dir.listFiles()?.filter { it.name.endsWith("TransFinitLauncher-Settings.json") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(30)?.forEach { f ->
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        requireContext(), requireContext().packageName + ".provider", f,
                    )
                    if (out.none { it.first == f.name }) out.add(f.name to uri)
                }
        } catch (e: Exception) {
            AppLog.log("Import", "dir listing skipped: ${e.javaClass.simpleName}")
        }
        return out.sortedByDescending { it.first }
    }

    private fun confirmImport(uri: Uri) {
        AppLog.log("Import", "confirm dialog shown for $uri")
        showDialog(
            requireContext().createDialog(
                title = R.string.backup_import,
                action = R.string.backup_import_action,
                message = R.string.backup_import_message,
                onAction = { applyImport(uri) },
            )
        )
    }

    private fun applyImport(uri: Uri) {
        AppLog.log("Import", "start uri=$uri")
        val entries = try {
            requireContext().contentResolver.openInputStream(uri)?.use { stream ->
                val maxBytes = 8 * 1024 * 1024
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw IllegalStateException("backup too large")
                    out.write(buf, 0, n)
                }
                SettingsBackup.decode(out.toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
        if (entries == null || entries.isEmpty()) {
            AppLog.log("Import", "FAIL decode null/empty uri=$uri")
            requireContext().showToast(R.string.backup_failed)
            return
        }
        try {
            prefs.importEntries(entries)
            AppLog.log("Import", "ok entries=${entries.size}")
        } catch (e: Exception) {
            e.printStackTrace()
            AppLog.log("Import", "FAIL ${e.javaClass.simpleName}: ${e.message}")
            requireContext().showToast(R.string.backup_failed)
            return
        }
        requireContext().showToast(R.string.backup_imported)
        activity?.recreate()
    }

    private fun showDataSafety() {
        showDialog(
            requireContext().createDialog(
                title = R.string.legal_data_safety,
                action = R.string.okay,
                messageText = getString(R.string.legal_data_safety_message),
            )
        )
    }

    private fun populateActionHints() {
        if (prefs.aboutClicked.not()) {
            val infoIcon = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_info)
            infoIcon?.setTint(requireContext().menuTextColor(prefs.textStyle(requireContext())))
            binding.aboutOlauncher.setCompoundDrawablesWithIntrinsicBounds(null, null, infoIcon, null)
        }
    }

    override fun onDestroyView() {
        // Dismissing the text size dialog applies any pending scale via its dismiss listener
        dialog?.dismiss()
        dialog = null
        applyTextSizeScale()
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        viewModel.checkForMessages.call()
        super.onDestroy()
    }
}
