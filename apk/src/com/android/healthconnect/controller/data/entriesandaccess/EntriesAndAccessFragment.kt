/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * ```
 *      http://www.apache.org/licenses/LICENSE-2.0
 * ```
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.data.entriesandaccess

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.View.GONE
import android.view.View.VISIBLE
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.access.AccessFragment
import com.android.healthconnect.controller.data.appdata.AppDataFragment.Companion.PERMISSION_TYPE_NAME_KEY
import com.android.healthconnect.controller.data.entries.AllEntriesFragment
import com.android.healthconnect.controller.data.entries.EntriesFragment
import com.android.healthconnect.controller.data.entries.EntriesViewModel
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.fromPermissionTypeName
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthfitness.flags.AconfigFlagHelper
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Fragment with [AllEntriesFragment] tab and [AccessFragment] tab. */
@AndroidEntryPoint(Fragment::class)
class EntriesAndAccessFragment : Hilt_EntriesAndAccessFragment() {

    @Inject lateinit var logger: HealthConnectLogger

    private lateinit var permissionType: HealthPermissionType
    private lateinit var viewPager: ViewPager2
    private lateinit var tabLayout: TabLayout
    private lateinit var tabLayoutDisabled: TabLayout
    private val legacyEntriesViewModel: EntriesViewModel by viewModels()
    private val newEntriesViewModel: NewEntriesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permissionTypeName =
            arguments?.getString(PERMISSION_TYPE_NAME_KEY)
                ?: throw IllegalArgumentException("PERMISSION_TYPE_NAME_KEY must be provided")
        permissionType = fromPermissionTypeName(permissionTypeName)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        val layout =
            if (AconfigFlagHelper.isEntriesPaginationEnabled()) {
                R.layout.fragment_entries_access_paginated
            } else {
                R.layout.fragment_entries_access
            }
        return inflater.inflate(layout, container, false)
    }

    override fun onResume() {
        super.onResume()
        if (!AconfigFlagHelper.isEntriesPaginationEnabled()) {
            legacyEntriesViewModel.shouldReloadEntries = true
        } else {
            newEntriesViewModel.refresh()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewPager = view.findViewById(R.id.view_pager)
        viewPager.adapter = ViewPagerAdapter(this, permissionType)
        tabLayout = view.findViewById(R.id.tab_layout)
        tabLayoutDisabled = view.findViewById(R.id.tab_layout_disabled)

        if (AconfigFlagHelper.isEntriesPaginationEnabled()) {
            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch {
                        newEntriesViewModel.entriesFragmentState
                            .map {
                                it is NewEntriesViewModel.EntriesFragmentState.WithData &&
                                    it.selectionState != null
                            }
                            .distinctUntilChanged()
                            .collectLatest { isDeleteState ->
                                updateUIForScreenState(isDeleteState)
                            }
                    }
                    launch {
                        newEntriesViewModel.entriesFragmentState
                            .map { it is NewEntriesViewModel.EntriesFragmentState.Loading }
                            .distinctUntilChanged()
                            .collectLatest { isLoading -> updateUIForLoading(isLoading) }
                    }
                }
            }
        } else {
            legacyEntriesViewModel.screenState.observe(viewLifecycleOwner) { screenState ->
                updateUIForScreenState(
                    screenState == EntriesViewModel.EntriesDeletionScreenState.DELETE
                )
            }
            legacyEntriesViewModel.isLoadingDateNavigation.observe(viewLifecycleOwner) { isLoading
                ->
                updateUIForLoading(isLoading)
            }
        }
    }

    private fun updateUIForScreenState(isDeleteState: Boolean) {
        val tabContainer = view?.findViewById<View>(R.id.tab_container)
        if (isDeleteState) {
            if (AconfigFlagHelper.isEntriesPaginationEnabled()) {
                tabContainer?.visibility = GONE
            } else {
                tabLayoutMediator(tabLayoutDisabled, isDeletionState = true)
                tabLayout.visibility = GONE
                tabLayoutDisabled.visibility = VISIBLE
            }

            viewPager.isUserInputEnabled = false
        } else {
            tabLayoutMediator(tabLayout, isDeletionState = false)
            tabContainer?.visibility = VISIBLE

            if (!AconfigFlagHelper.isEntriesPaginationEnabled()) {
                tabLayout.visibility = VISIBLE
                tabLayoutDisabled.visibility = GONE
            }

            viewPager.isUserInputEnabled = true
        }
    }

    private fun updateUIForLoading(isLoading: Boolean) {
        val entriesTab = tabLayout.getTabAt(0)
        if (isLoading) {
            entriesTab?.view?.importantForAccessibility =
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        } else {
            view?.post {
                entriesTab?.view?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
        }
    }

    private fun tabLayoutMediator(tabLayout: TabLayout, isDeletionState: Boolean) {
        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
                if (position == 0) {
                    tab.text = getString(R.string.tab_entries)
                } else {
                    tab.text = getString(R.string.tab_access)
                }
                tab.view.isEnabled = !isDeletionState
            }
            .attach()
    }

    class ViewPagerAdapter(
        fragment: EntriesAndAccessFragment,
        private val permissionType: HealthPermissionType,
    ) : FragmentStateAdapter(fragment) {

        override fun getItemCount(): Int = 2

        override fun createFragment(position: Int): Fragment {
            val fragment: Fragment =
                if (position == 0) {
                    if (AconfigFlagHelper.isEntriesPaginationEnabled()) {
                        EntriesFragment()
                    } else {
                        AllEntriesFragment()
                    }
                } else {
                    AccessFragment()
                }
            fragment.arguments =
                Bundle().apply { putString(PERMISSION_TYPE_NAME_KEY, permissionType.name) }
            return fragment
        }
    }
}
