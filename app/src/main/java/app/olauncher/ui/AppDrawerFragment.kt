package app.olauncher.ui

import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.Recycler
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.HomeAppIdentity
import app.olauncher.data.HomeTile
import app.olauncher.data.findHomeApp
import app.olauncher.data.Prefs
import app.olauncher.data.TileTransferMode
import app.olauncher.data.tileAt
import app.olauncher.data.updateTileAt
import app.olauncher.databinding.FragmentAppDrawerBinding
import app.olauncher.helper.applyTextStyle
import app.olauncher.helper.applyTextStyleRecursively
import app.olauncher.helper.deletePinnedShortcut
import app.olauncher.helper.hasUsageStatsAccess
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.helper.isSystemApp
import app.olauncher.helper.menuTextColor
import app.olauncher.helper.searchIconDrawable
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openUrl
import app.olauncher.helper.showGroupNameDialog
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.showToast
import app.olauncher.helper.textStyle
import app.olauncher.helper.loadUsageStats
import app.olauncher.helper.uninstall
import kotlinx.coroutines.launch

class AppDrawerFragment : BaseFragment() {

    companion object {
        private const val DRAWER_PANEL_ALPHA = 216
        private const val MENU_APP_INFO = 1
        private const val MENU_UNINSTALL = 2
        private const val MENU_COPY = 3
        private const val MENU_CUT = 4
    }

    private lateinit var prefs: Prefs
    private lateinit var adapter: AppDrawerAdapter
    private lateinit var linearLayoutManager: LinearLayoutManager
    private var searchTextView: TextView? = null

    private var flag = Constants.FLAG_LAUNCH_APP
    private var canRename = false
    private var groupSlot = 0
    private var groupPath = IntArray(0)
    private var currentAppList: List<AppModel>? = null
    private var currentPrivateSpaceApps: List<AppModel>? = null
    private var currentPrivateSpaceLocked: Boolean = true
    private var currentPrivateSpaceAvailable: Boolean = false
    private var usageStats: Map<String, Long> = emptyMap()

    private val viewModel: MainViewModel by activityViewModels()
    private var _binding: FragmentAppDrawerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAppDrawerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        arguments?.let {
            flag = it.getInt(Constants.Key.FLAG, Constants.FLAG_LAUNCH_APP)
            canRename = it.getBoolean(Constants.Key.RENAME, false)
            groupSlot = it.getInt(Constants.Key.GROUP_SLOT, 0)
            groupPath = it.getIntArray(Constants.Key.GROUP_PATH) ?: IntArray(0)
        }

        initViews()
        initSearch()
        initAdapter()
        initObservers()
        initClickListeners()
    }

    private fun initViews() {
        try {
            searchTextView = binding.search.findViewById(R.id.search_src_text)
            searchTextView?.gravity = prefs.appLabelAlignment
        binding.search.setOnClickListener {
            searchTextView?.requestFocus()
            binding.search.showKeyboard()
        }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        updateHeaderActions()
        applyTextStyle()
    }

    private fun applyTextStyle() {
        val spec = prefs.textStyle(requireContext())
        binding.search.findViewById<android.widget.ImageView>(R.id.search_mag_icon)
            ?.setImageDrawable(requireContext().searchIconDrawable(spec))
        binding.search.applyTextStyleRecursively(spec)
        binding.createGroup.applyTextStyle(spec)
        binding.appRename.applyTextStyle(spec)
        binding.sortAlphabetical?.applyTextStyle(spec)
        binding.sortUsage?.applyTextStyle(spec)
        binding.precisionScrollBar.applyTextColor(requireContext().menuTextColor(spec))
        binding.root.background?.mutate()?.alpha = DRAWER_PANEL_ALPHA
    }

    private fun homeAppSlot(): Int? = when {
        flag >= Constants.FLAG_SET_HOME_APP_BASE -> flag - Constants.FLAG_SET_HOME_APP_BASE
        flag in Constants.FLAG_SET_HOME_APP_1..Constants.FLAG_SET_HOME_APP_8 ->
            flag - Constants.FLAG_SET_HOME_APP_1 + 1
        else -> null
    }

    private fun updateHeaderActions() {
        val homeAppSlot = homeAppSlot()
        val pickingTile = groupSlot != 0
        val canCreateGroup = pickingTile || homeAppSlot != null && homeAppSlot in 1..Constants.MAX_HOME_SLOTS
        binding.createGroup.isVisible = canCreateGroup && binding.search.query.isBlank()
        val tile = tileAtGroupPath()
        val renaming = tile is HomeTile.Group
        val renamingApp = tile is HomeTile.App
        binding.createGroup.text = getString(
            if (renaming) R.string.group_rename_short else R.string.group_create_short
        )
        binding.appRename.isVisible = renamingApp || (canRename && binding.search.query.isNotBlank())
        updateSortButtons()
    }

    private fun updateSortButtons() {
        val queryBlank = binding.search.query.isBlank()
        binding.sortRow?.isVisible = queryBlank
        if (!queryBlank) return
        binding.sortUsage?.isVisible = requireContext().hasUsageStatsAccess()
        val usage = prefs.appSortOrder == Constants.SORT_USAGE
        binding.sortAlphabetical?.setTextAppearance(if (usage) R.style.TextSmall else R.style.TextSmallBold)
        binding.sortUsage?.setTextAppearance(if (usage) R.style.TextSmallBold else R.style.TextSmall)
    }

    private fun sortedApps(apps: List<AppModel>): List<AppModel> {
        if (prefs.appSortOrder != Constants.SORT_USAGE || binding.search.query.isNotBlank())
            return apps
        val stats = usageStats
        return apps.sortedWith(
            compareByDescending<AppModel> { stats[it.appPackage] ?: -1L }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.appLabel }
        )
    }

    private fun refreshAppList() {
        if (flag == Constants.FLAG_HIDDEN_APPS) {
            viewModel.hiddenApps.value?.let { adapter.setAppList(sortedApps(it).toMutableList()) }
        } else {
            updateCombinedAppList()
        }
        adapter.filter.filter(binding.search.query)
        binding.recyclerView.scrollToPosition(0)
        updatePrecisionScrollBar()
    }

    private fun setSortOrder(order: Int) {
        if (prefs.appSortOrder == order) return
        prefs.appSortOrder = order
        if (order == Constants.SORT_USAGE && usageStats.isEmpty() && requireContext().hasUsageStatsAccess())
            loadUsageStatsAsync()
        else
            refreshAppList()
        updateSortButtons()
    }

    private fun loadUsageStatsAsync() {
        viewLifecycleOwner.lifecycleScope.launch {
            usageStats = requireContext().loadUsageStats()
            if (prefs.appSortOrder == Constants.SORT_USAGE) refreshAppList()
        }
    }

    private fun tileAtGroupPath(): HomeTile? {
        if (groupSlot == 0) return null
        val root = prefs.getHomeGroup(groupSlot) ?: return null
        return root.tileAt(groupPath.toList())
    }

    private fun initSearch() {
        binding.search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                if (query?.startsWith("!") == true)
                    requireContext().openUrl(Constants.URL_DUCK_SEARCH + query.replace(" ", "%20"))
                return true
            }

            override fun onQueryTextChange(newText: String): Boolean {
                try {
                    adapter.filter.filter(newText)
                    updateHeaderActions()
                    updatePrecisionScrollBar()
                    return true
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return false
            }
        })
    }

    private fun onAppLongClick(appModel: AppModel, anchor: View) {
        val identity = HomeAppIdentity(
            packageName = appModel.appPackage,
            user = appModel.user.toString(),
            activityClassName = (appModel as? AppModel.App)?.activityClassName,
            shortcutId = (appModel as? AppModel.PinnedShortcut)?.shortcutId,
        )
        val slots = (1..Constants.MAX_HOME_SLOTS).mapNotNull { slot ->
            prefs.getSlotTile(slot).takeUnless { it is HomeTile.Empty }?.let { slot to it }
        }.toMap()
        val location = findHomeApp(slots, identity)
        if (location != null) {
            viewModel.requestHomeLocation(location)
            findNavController().popBackStack(R.id.mainFragment, false)
            return
        }
        anchor.showPopupMenu(
            configure = { menu ->
                menu.add(Menu.NONE, MENU_APP_INFO, 0, R.string.tile_app_info)
                menu.add(Menu.NONE, MENU_UNINSTALL, 1, R.string.app_uninstall)
                menu.add(Menu.NONE, MENU_COPY, 2, R.string.copy)
                menu.add(Menu.NONE, MENU_CUT, 3, R.string.tile_cut)
            },
        ) { item ->
            when (item.itemId) {
                MENU_APP_INFO -> {
                    openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                    findNavController().popBackStack(R.id.mainFragment, false)
                }
                MENU_UNINSTALL -> deleteApp(appModel)
                MENU_COPY -> selectAppForMenu(appModel, TileTransferMode.COPY)
                MENU_CUT -> selectAppForMenu(appModel, TileTransferMode.CUT)
            }
        }
    }

    private fun deleteApp(appModel: AppModel) {
        when (appModel) {
            is AppModel.PrivateSpaceHeader -> Unit
            is AppModel.PinnedShortcut ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                    requireContext().deletePinnedShortcut(
                        packageName = appModel.appPackage,
                        shortcutIdToDelete = appModel.shortcutId,
                        user = appModel.user,
                    )
                }
            is AppModel.App -> {
                if (appModel.user != Process.myUserHandle()) {
                    openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                } else if (requireContext().isSystemApp(appModel.appPackage, appModel.user)) {
                    requireContext().showToast(getString(R.string.system_app_cannot_delete))
                    openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                } else {
                    requireContext().uninstall(appModel.appPackage)
                }
            }
        }
        viewModel.getAppList()
    }

    private fun selectAppForMenu(appModel: AppModel, mode: TileTransferMode) {
        val tile = homeTileFor(appModel) ?: return
        viewModel.requestHomeTile(tile, mode)
        findNavController().popBackStack(R.id.mainFragment, false)
    }

    private fun homeTileFor(appModel: AppModel): HomeTile.App? = when (appModel) {
        is AppModel.App -> HomeTile.App(
            label = appModel.appLabel,
            packageName = appModel.appPackage,
            activityClassName = appModel.activityClassName ?: "",
            user = appModel.user.toString(),
        )
        is AppModel.PinnedShortcut -> HomeTile.App(
            label = appModel.appLabel,
            packageName = appModel.appPackage,
            activityClassName = "",
            user = appModel.user.toString(),
            isShortcut = true,
            shortcutId = appModel.shortcutId,
        )
        is AppModel.PrivateSpaceHeader -> null
    }

    private fun initAdapter() {
        adapter = AppDrawerAdapter(
            flag,
            prefs.appLabelAlignment,
            textStyle = prefs.textStyle(requireContext()),
            appClickListener = { appModel ->
                if (groupSlot != 0) {
                    saveTileApp(appModel)
                    findNavController().popBackStack(R.id.mainFragment, false)
                } else {
                    viewModel.selectedApp(appModel, flag)
                    if (flag == Constants.FLAG_LAUNCH_APP || flag == Constants.FLAG_HIDDEN_APPS)
                        findNavController().popBackStack(R.id.mainFragment, false)
                    else
                        closeDrawer()
                }
            },
            appLongClickListener = { appModel, anchor -> onAppLongClick(appModel, anchor) },
            appInfoListener = {
                openAppInfo(
                    requireContext(),
                    it.user,
                    it.appPackage
                )
                findNavController().popBackStack(R.id.mainFragment, false)
            },
            appDeleteListener = { appModel -> deleteApp(appModel) },
            appHideListener = { appModel, position ->
                if (appModel is AppModel.PinnedShortcut) {
                    requireContext().showToast("Hiding pinned shortcuts is not supported")
                    return@AppDrawerAdapter
                }
                adapter.appFilteredList.removeAt(position)
                adapter.notifyItemRemoved(position)
                adapter.appsList.remove(appModel)

                val newSet = mutableSetOf<String>()
                newSet.addAll(prefs.hiddenApps)
                if (flag == Constants.FLAG_HIDDEN_APPS)
                    newSet.remove(appModel.appPackage + "|" + appModel.user.toString())
                else
                    newSet.add(appModel.appPackage + "|" + appModel.user.toString())

                prefs.hiddenApps = newSet
                if (newSet.isEmpty())
                    closeDrawer()
                if (prefs.firstHide) {
                    binding.search.hideKeyboard()
                    prefs.firstHide = false
                    viewModel.showDialog.postValue(Constants.Dialog.HIDDEN)
                    findNavController().navigate(R.id.action_appListFragment_to_settingsFragment2)
                }
                viewModel.getAppList()
                viewModel.getHiddenApps()
            },
            appRenameListener = { appModel, renameLabel ->
                val identifier = when (appModel) {
                    is AppModel.PinnedShortcut -> appModel.identity
                    is AppModel.App -> appModel.appPackage
                    else -> return@AppDrawerAdapter
                }
                prefs.setAppRenameLabel(identifier, renameLabel)
                viewModel.getAppList()
            },
            privateSpaceToggleListener = {
                viewModel.togglePrivateSpaceLock()
            },
            privateSpaceSettingsListener = {
                viewModel.openPrivateSpaceSettings()
                findNavController().popBackStack(R.id.mainFragment, false)
            }
        )
        adapter.onFilterPublished = { binding.recyclerView.scrollToPosition(0) }

        linearLayoutManager = object : LinearLayoutManager(requireContext()) {
            override fun scrollVerticallyBy(
                dx: Int,
                recycler: Recycler,
                state: RecyclerView.State,
            ): Int {
                val scrollRange = super.scrollVerticallyBy(dx, recycler, state)
                val overScroll = dx - scrollRange
                if (overScroll < -10 && binding.recyclerView.scrollState == RecyclerView.SCROLL_STATE_DRAGGING)
                    checkMessageAndExit()
                return scrollRange
            }
        }

        binding.recyclerView.layoutManager = linearLayoutManager
        binding.recyclerView.adapter = adapter
        binding.precisionScrollBar.attach(binding.recyclerView) { position ->
            adapter.appFilteredList.getOrNull(position)?.appLabel.orEmpty()
        }
        binding.recyclerView.addOnScrollListener(getRecyclerViewOnScrollListener())
        binding.recyclerView.itemAnimator = null
        if (requireContext().isEinkDisplay())
            binding.recyclerView.overScrollMode = View.OVER_SCROLL_NEVER
        else if (requireContext().isSystemAnimationsDisabled().not())
            binding.recyclerView.layoutAnimation =
                AnimationUtils.loadLayoutAnimation(requireContext(), R.anim.layout_anim_from_bottom)
    }

    private fun initObservers() {
        viewModel.firstOpen.observe(viewLifecycleOwner) {
        }
        if (flag == Constants.FLAG_HIDDEN_APPS) {
            viewModel.hiddenApps.observe(viewLifecycleOwner) {
                it?.let {
                    adapter.setAppList(sortedApps(it).toMutableList())
                }
            }
        } else {
            viewModel.appList.observe(viewLifecycleOwner) {
                currentAppList = it
                updateCombinedAppList()
            }
            if (prefs.appSortOrder == Constants.SORT_USAGE && requireContext().hasUsageStatsAccess())
                loadUsageStatsAsync()
            if (flag == Constants.FLAG_LAUNCH_APP) {
                viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) {
                    currentPrivateSpaceAvailable = it
                    updateCombinedAppList()
                }
                viewModel.privateSpaceLocked.observe(viewLifecycleOwner) {
                    currentPrivateSpaceLocked = it
                    updateCombinedAppList()
                }
                viewModel.privateSpaceApps.observe(viewLifecycleOwner) {
                    currentPrivateSpaceApps = it
                    updateCombinedAppList()
                }
            }
        }
    }

    private fun updateCombinedAppList() {
        val apps = currentAppList ?: return
        val combined = sortedApps(apps).toMutableList()

        if (flag == Constants.FLAG_LAUNCH_APP && currentPrivateSpaceAvailable) {
            combined.add(AppModel.PrivateSpaceHeader(isLocked = currentPrivateSpaceLocked))
            if (!currentPrivateSpaceLocked) {
                currentPrivateSpaceApps?.let { combined.addAll(it) }
            }
        }

        adapter.setAppList(combined)
        adapter.filter.filter(binding.search.query)
        updatePrecisionScrollBar()
    }

    private fun updatePrecisionScrollBar() {
        binding.precisionScrollBar.isVisible =
            binding.search.query.isBlank() && adapter.itemCount > 0
    }

    private fun renameTileApp() {
        val root = prefs.getHomeGroup(groupSlot) ?: return
        val path = groupPath.toList()
        val tile = root.tileAt(path) as? HomeTile.App ?: return
        showGroupNameDialog(
            initialName = tile.label,
            title = R.string.tile_rename_title,
            action = R.string.group_rename_action,
            hint = R.string.tile_name_hint,
        ) { label ->
            prefs.setHomeGroup(groupSlot, root.updateTileAt(path) { tile.copy(label = label) })
            viewModel.refreshHome(false)
            closeDrawer()
        }
    }

    private fun createOrRenameGroupTile() {
        val root = prefs.getHomeGroup(groupSlot) ?: return
        val path = groupPath.toList()
        val existing = root.tileAt(path) as? HomeTile.Group
        showGroupNameDialog(
            initialName = existing?.label.orEmpty(),
            title = if (existing != null) R.string.group_rename_title else R.string.group_create_title,
            action = if (existing != null) R.string.group_rename_action else R.string.group_create_action,
        ) { label ->
            val updated = if (existing != null)
                root.updateTileAt(path) { existing.copy(label = label) }
            else
                root.updateTileAt(path) { tile ->
                    val children = if (tile is HomeTile.App) listOf(tile) else listOf(HomeTile.Empty)
                    HomeTile.Group(label, children)
                }
            prefs.setHomeGroup(groupSlot, updated)
            viewModel.refreshHome(false)
            closeDrawer()
        }
    }

    private fun saveTileApp(appModel: AppModel) {
        val tile = homeTileFor(appModel) ?: return
        val root = prefs.getHomeGroup(groupSlot) ?: return
        prefs.setHomeGroup(groupSlot, root.updateTileAt(groupPath.toList()) { tile })
    }

    private fun initClickListeners() {
        binding.createGroup.setOnClickListener {
            if (groupSlot != 0) {
                createOrRenameGroupTile()
                return@setOnClickListener
            }
            val slot = homeAppSlot() ?: return@setOnClickListener
            if (slot !in 1..Constants.MAX_HOME_SLOTS) return@setOnClickListener
            showGroupNameDialog { label ->
                prefs.setHomeGroup(slot, HomeTile.Group(label, listOf(HomeTile.Empty)))
                prefs.clearHomeApp(slot)
                viewModel.refreshHome(false)
                closeDrawer()
            }
        }

        binding.appRename.setOnClickListener {
            if (groupSlot != 0) {
                renameTileApp()
                return@setOnClickListener
            }
            val name = binding.search.query.toString().trim()
            if (name.isEmpty()) {
                requireContext().showToast(getString(R.string.type_a_new_app_name_first))
                binding.search.showKeyboard()
                return@setOnClickListener
            }

            val slot = homeAppSlot()
            if (slot != null) {
                val tile = prefs.getSlotTile(slot)
                if (tile is HomeTile.App) prefs.setSlotTile(slot, tile.copy(label = name))
            }
            closeDrawer()
        }

        binding.sortAlphabetical?.setOnClickListener { setSortOrder(Constants.SORT_ALPHABETICAL) }
        binding.sortUsage?.setOnClickListener { setSortOrder(Constants.SORT_USAGE) }
    }

    private fun getRecyclerViewOnScrollListener(): RecyclerView.OnScrollListener {
        return object : RecyclerView.OnScrollListener() {

            var onTop = false

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                when (newState) {

                    RecyclerView.SCROLL_STATE_DRAGGING -> {
                        onTop = !recyclerView.canScrollVertically(-1)
                        if (onTop)
                            binding.search.hideKeyboard()
                    }

                    RecyclerView.SCROLL_STATE_IDLE -> {
                        if (!recyclerView.canScrollVertically(1))
                            binding.search.hideKeyboard()
                        else if (!recyclerView.canScrollVertically(-1))
                            if (!onTop && isRemoving.not())
                                binding.search.showKeyboard(prefs.autoShowKeyboard)
                    }
                }
            }
        }
    }

    private fun checkMessageAndExit() {
        if (!closeDrawer()) return
        if (flag == Constants.FLAG_LAUNCH_APP)
            viewModel.checkForMessages.call()
    }

    // Pops only the drawer. A plain popBackStack() from a late overscroll frame could pop the
    // home screen too, leaving a drawer that auto-launch and back can't close (#766)
    private fun closeDrawer() = findNavController().popBackStack(R.id.appListFragment, true)

    override fun onStop() {
        binding.search.hideKeyboard()
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        searchTextView = null
        _binding = null
    }
}
