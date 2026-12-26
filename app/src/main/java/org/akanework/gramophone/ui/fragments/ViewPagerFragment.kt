package org.akanework.gramophone.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.akanework.gramophone.musicdl.DsoMusicHomeScreen
import org.akanework.gramophone.musicdl.MusicDlLocalStore
import org.akanework.gramophone.ui.GramophoneTheme

class ViewPagerFragment : BaseFragment(true) {
    lateinit var appBarLayout: AppBarLayout
        private set
    val recycledViewPool = RecyclerView.RecycledViewPool()

    private val _noOverlayBackStack = MutableStateFlow(true)
    private val noOverlayBackStack: StateFlow<Boolean> = _noOverlayBackStack.asStateFlow()

    private val backStackListener = FragmentManager.OnBackStackChangedListener {
        updateOverlayState()
    }

    private fun updateOverlayState() {
        val count = activity?.supportFragmentManager?.backStackEntryCount ?: 0
        _noOverlayBackStack.value = count == 0 && !isHidden
    }

    override fun onResume() {
        super.onResume()
        requireActivity().supportFragmentManager.addOnBackStackChangedListener(backStackListener)
        updateOverlayState()
    }

    override fun onPause() {
        requireActivity().supportFragmentManager.removeOnBackStackChangedListener(backStackListener)
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        updateOverlayState()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        MusicDlLocalStore.ensureInitialized(requireContext())
        appBarLayout = AppBarLayout(requireContext())
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GramophoneTheme(pureDark = false) {
                    DsoMusicHomeScreen(
                        activity = mainActivity,
                        noOverlayBackStackFlow = noOverlayBackStack,
                    )
                }
            }
            post { mainActivity.maybeReportFullyDrawn() }
        }
    }

    fun maybeReportFullyDrawn(itemId: Int) {
        if (view != null) {
            mainActivity.maybeReportFullyDrawn()
        }
    }
}
