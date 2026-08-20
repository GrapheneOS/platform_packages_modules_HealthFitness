/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.healthconnect.cts.ui.permissions

import android.content.pm.PackageManager
import android.health.connect.HealthPermissions.READ_BODY_FAT
import android.health.connect.HealthPermissions.READ_HEIGHT
import android.health.connect.HealthPermissions.WRITE_BODY_FAT
import android.health.connect.HealthPermissions.WRITE_HEIGHT
import android.healthconnect.cts.ui.HealthConnectBaseTest
import android.healthconnect.testing.cts.PermissionUtils
import android.healthconnect.testing.cts.ui.ActivityLauncher.launchMainActivity
import android.healthconnect.testing.cts.ui.UiTestUtils.TEST_APP_NAME
import android.healthconnect.testing.cts.ui.UiTestUtils.TEST_APP_PACKAGE_NAME
import android.healthconnect.testing.cts.ui.UiTestUtils.clickOnDescAndWaitForNewWindow
import android.healthconnect.testing.cts.ui.UiTestUtils.findObject
import android.healthconnect.testing.cts.ui.UiTestUtils.findTextAndClick
import android.healthconnect.testing.cts.ui.UiTestUtils.navigateBackToHomeScreen
import android.healthconnect.testing.cts.ui.UiTestUtils.navigateToManagePermissionsForApp
import android.healthconnect.testing.cts.ui.UiTestUtils.revokePermissionViaPackageManager
import android.healthconnect.testing.cts.ui.UiTestUtils.scrollDownToAndFindText
import android.healthconnect.testing.cts.ui.UiTestUtils.verifyTextNotFound
import android.healthconnect.testing.cts.ui.UiTestUtils.waitDisplayed
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ManageAppHealthPermissionUITest : HealthConnectBaseTest() {

    @get:Rule val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun showDeclaredPermissions() {
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            waitDisplayed(By.text("Allowed to read"))
            scrollDownToAndFindText("Activity")
            findTextAndClick("Activity")
            scrollDownToAndFindText("Steps")
        }
    }

    @Test
    fun showsDeclaredPermissions_doesNotShowNormalPermissions() {
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            scrollDownToAndFindText("Activity")
            verifyTextNotFound("Medical device information")
            verifyTextNotFound("Device UDI")
            verifyTextNotFound("WRITE_DEVICE_UDI")
        }
    }

    @Test
    fun grantPermission_updatesAppPermissions() {
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            waitDisplayed(By.text("Allowed to read"))
            scrollDownToAndFindText("Allowed to write")

            // TODO(b/447325422): Use content description once toggles have A11y support
            scrollDownToAndFindText("Body measurements")
            findObject(By.scrollable(true)).scroll(Direction.DOWN, 0.5f)
            findTextAndClick("Body measurements")
            scrollDownToAndFindText("Body fat")
            findTextAndClick("Body fat")
            clickOnDescAndWaitForNewWindow("Navigate up")

            assertPermGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
            assertPermNotGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        }
    }

    @Test
    fun revokePermission_updatesAppPermissions() {
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, READ_BODY_FAT)
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, READ_HEIGHT)
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            waitDisplayed(By.text("Allowed to read"))
            scrollDownToAndFindText("Allowed to write")

            // TODO(b/447325422): Use content description once toggles have A11y support
            scrollDownToAndFindText("Body measurements")
            findObject(By.scrollable(true)).scroll(Direction.DOWN, 0.5f)
            findTextAndClick("Body measurements")
            scrollDownToAndFindText("Body fat")
            findTextAndClick("Body fat")
            clickOnDescAndWaitForNewWindow("Navigate up")

            assertPermNotGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
            assertPermGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        }
    }

    @Test
    fun grantAllPermissionsForCategory_updatesAppPermissions() {
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            waitDisplayed(By.text("Allowed to read"))
            scrollDownToAndFindText("Allowed to write")

            // TODO(b/447325422): Use content description once toggles have A11y support
            scrollDownToAndFindText("Body measurements")
            findObject(By.scrollable(true)).scroll(Direction.DOWN, 0.5f)
            val preferenceRow = findObject(By.hasDescendant(By.text("Body measurements")))
            val switchWidget = preferenceRow.parent.findObject(By.checkable(true))
            switchWidget.click()
            clickOnDescAndWaitForNewWindow("Navigate up")

            assertPermGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
            assertPermGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        }
    }

    @Test
    fun revokeAllPermissionsForCategory_updatesAppPermissions() {
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, READ_BODY_FAT)
        revokePermissionViaPackageManager(context, TEST_APP_PACKAGE_NAME, READ_HEIGHT)
        context.launchMainActivity {
            navigateToManagePermissionsForApp(TEST_APP_NAME)
            scrollDownToAndFindText("Fitness and wellness")
            findTextAndClick("Fitness and wellness")
            waitDisplayed(By.text("Allowed to read"))
            scrollDownToAndFindText("Allowed to write")

            // TODO(b/447325422): Use content description once toggles have A11y support
            scrollDownToAndFindText("Body measurements")
            findObject(By.scrollable(true)).scroll(Direction.DOWN, 0.5f)
            val preferenceRow = findObject(By.hasDescendant(By.text("Body measurements")))
            val switchWidget = preferenceRow.parent.findObject(By.checkable(true))
            switchWidget.click()
            clickOnDescAndWaitForNewWindow("Navigate up")

            assertPermNotGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_BODY_FAT)
            assertPermNotGrantedForApp(TEST_APP_PACKAGE_NAME, WRITE_HEIGHT)
        }
    }

    @Throws(Exception::class)
    private fun assertPermNotGrantedForApp(packageName: String, permName: String) {
        assertThat(context.packageManager.checkPermission(permName, packageName))
            .isEqualTo(PackageManager.PERMISSION_DENIED)
    }

    @Throws(Exception::class)
    private fun assertPermGrantedForApp(packageName: String, permName: String) {
        assertThat(context.packageManager.checkPermission(permName, packageName))
            .isEqualTo(PackageManager.PERMISSION_GRANTED)
    }

    @Before
    fun setup() {
        PermissionUtils.grantAllHealthPermissions(TEST_APP_PACKAGE_NAME)
        navigateBackToHomeScreen()
    }

    @After
    fun tearDown() {
        PermissionUtils.grantAllHealthPermissions(TEST_APP_PACKAGE_NAME)
        navigateBackToHomeScreen()
    }
}
