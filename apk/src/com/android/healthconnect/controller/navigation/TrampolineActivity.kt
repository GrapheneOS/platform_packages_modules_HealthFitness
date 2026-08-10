/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 *
 */

package com.android.healthconnect.controller.navigation

import android.content.Intent
import android.health.connect.HealthConnectManager
import android.health.connect.common.DeviceUtils
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import com.android.healthconnect.controller.MainActivity
import com.android.healthconnect.controller.data.DataManagementActivity
import com.android.healthconnect.controller.onboarding.ConnectAppsOnboardingActivity
import com.android.healthconnect.controller.utils.activity.EmbeddingUtils.maybeRedirectIntoTwoPaneSettings
import com.android.healthfitness.beta.Flags.showHealthPermissions
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * A proxy activity that starts health connect screens. This activity validates intents and handles
 * errors starting health connect screens.
 */
@AndroidEntryPoint(FragmentActivity::class)
class TrampolineActivity : Hilt_TrampolineActivity() {

    companion object {
        private const val TAG = "TrampolineActivity"
    }

    @Inject lateinit var deviceUtils: DeviceUtils

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // This flag ensures a non system app cannot show an overlay on Health Connect. b/313425281
        window.addSystemFlags(
            WindowManager.LayoutParams.SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS
        )
        // Handles unsupported devices and user profiles.
        if (!deviceUtils.isHealthConnectFullyAvailable(this)) {
            Log.e(TAG, "Health connect is not available for this user or hardware, finishing!")
            finish()
            return
        }

        // Handles large screen support in settings.
        if (maybeRedirectIntoTwoPaneSettings(this)) {
            finish()
            return
        }

        val targetIntent =
            when (intent.action) {
                HealthConnectManager.ACTION_HEALTH_HOME_SETTINGS -> {
                    Intent(this, MainActivity::class.java)
                }
                HealthConnectManager.ACTION_MANAGE_HEALTH_DATA -> {
                    Intent(this, DataManagementActivity::class.java)
                }
                HealthConnectManager.ACTION_SYNC_MORE_APPS -> {
                    Intent(this, ConnectAppsOnboardingActivity::class.java)
                }
                HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS -> {
                    if (showHealthPermissions()) {
                        Intent(this, MainActivity::class.java).apply {
                            flags =
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            val packageName =
                                intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME) ?: callingPackage
                            if (!packageName.isNullOrEmpty()) {
                                putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
                            }
                        }
                    } else {
                        Intent(this, MainActivity::class.java)
                    }
                }
                else -> {
                    // Default to open Health Connect MainActivity
                    Intent(this, MainActivity::class.java)
                }
            }

        startActivity(targetIntent)
        finish()
    }
}
