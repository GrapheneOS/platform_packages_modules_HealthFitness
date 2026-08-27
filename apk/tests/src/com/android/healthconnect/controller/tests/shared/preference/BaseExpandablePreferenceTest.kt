/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.healthconnect.controller.tests.shared.preference

import android.content.Context
import androidx.appcompat.view.ContextThemeWrapper
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.shared.preference.BaseExpandablePreference
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BaseExpandablePreferenceTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    @BindValue val healthConnectLogger: HealthConnectLogger = mock()

    private lateinit var context: Context
    private lateinit var preferenceManager: PreferenceManager
    private lateinit var preferenceScreen: PreferenceScreen

    private class TestExpandablePreference(context: Context) : BaseExpandablePreference(context) {
        override fun getDropDownIconId(): Int = R.id.expand_arrow
    }

    @Before
    fun setup() {
        hiltRule.inject()
        context = ContextThemeWrapper(getApplicationContext(), R.style.Theme_HealthConnect)
        preferenceManager = PreferenceManager(context)
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
    }

    @Test
    fun addPreference_whenCollapsed_setsChildPreferenceNotVisible() {
        val expandablePreference = TestExpandablePreference(context).apply { setExpanded(false) }
        preferenceScreen.addPreference(expandablePreference)
        val childPreference = Preference(context)

        expandablePreference.addPreference(childPreference)

        assertThat(childPreference.isVisible).isFalse()
    }

    @Test
    fun addPreference_whenExpanded_setsChildPreferenceVisible() {
        val expandablePreference = TestExpandablePreference(context).apply { setExpanded(true) }
        preferenceScreen.addPreference(expandablePreference)
        val childPreference = Preference(context)

        expandablePreference.addPreference(childPreference)

        assertThat(childPreference.isVisible).isTrue()
    }

    @Test
    fun setExpanded_toTrue_updatesAllChildPreferencesToVisible() {
        val expandablePreference = TestExpandablePreference(context).apply { setExpanded(false) }
        preferenceScreen.addPreference(expandablePreference)
        val child1 = Preference(context)
        val child2 = Preference(context)
        expandablePreference.addPreference(child1)
        expandablePreference.addPreference(child2)

        assertThat(child1.isVisible).isFalse()
        assertThat(child2.isVisible).isFalse()

        expandablePreference.setExpanded(true)

        assertThat(expandablePreference.mIsExpanded).isTrue()
        assertThat(child1.isVisible).isTrue()
        assertThat(child2.isVisible).isTrue()
    }

    @Test
    fun setExpanded_toFalse_updatesAllChildPreferencesToNotVisible() {
        val expandablePreference = TestExpandablePreference(context).apply { setExpanded(true) }
        preferenceScreen.addPreference(expandablePreference)
        val child1 = Preference(context)
        val child2 = Preference(context)
        expandablePreference.addPreference(child1)
        expandablePreference.addPreference(child2)

        assertThat(child1.isVisible).isTrue()
        assertThat(child2.isVisible).isTrue()

        expandablePreference.setExpanded(false)

        assertThat(expandablePreference.mIsExpanded).isFalse()
        assertThat(child1.isVisible).isFalse()
        assertThat(child2.isVisible).isFalse()
    }
}
