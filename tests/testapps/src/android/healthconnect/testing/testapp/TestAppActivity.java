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

package android.healthconnect.testing.testapp;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/**
 * Receives requests from test cases and forwards to Health Connect.
 *
 * <p>Used for testing HC API calls on behalf of other apps in the foreground.
 */
public class TestAppActivity extends Activity {
    private static final String TAG = TestAppActivity.class.getSimpleName();

    private boolean mFinishCalled = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mFinishCalled) {
            mFinishCalled = true;
            Intent intent = getIntent();
            Log.d(TAG, TAG + " onCreate(): " + intent + " - extra: " + intent.getExtras());
            Intent returnIntent =
                    TestAppHelper.handleRequest(getApplicationContext(), intent.getExtras());
            // Return the result to the test.
            setResult(RESULT_OK, returnIntent);
            finish();
        }
    }
}
