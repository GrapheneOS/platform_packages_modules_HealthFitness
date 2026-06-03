/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.server.healthconnect.common;

import android.annotation.Hide;

import java.util.List;
import java.util.function.Function;

/**
 * A utility class to calculate how many items from a list can be consumed within a given weight
 * limit.
 */
@Hide
public final class SampleLimiter {

    /**
     * Calculates the number of items that can be consumed from the given list without exceeding the
     * total weight limit.
     *
     * @param items The list of items to consume.
     * @param weightLookup A function to look up the weight of an item.
     * @param limit The total weight limit.
     * @param currentTotalWeight The current accumulated weight before consuming items from the
     *     list.
     * @param currentTotalCount The current accumulated count of items before consuming items from
     *     the list.
     * @param <I> The type of items in the list.
     * @return A {@link LimitResult} containing the number of consumed items and their total weight.
     */
    public static <I> LimitResult calculateLimit(
            List<I> items,
            Function<I, Integer> weightLookup,
            int limit,
            int currentTotalWeight,
            int currentTotalCount) {
        int consumedCount = 0;
        int accumulatedWeight = 0;
        for (I item : items) {
            int weight = weightLookup.apply(item);
            // Ensure at least one item is consumed if currentTotalCount is 0,
            // otherwise break if the weight limit is exceeded.
            if ((currentTotalCount + consumedCount) > 0
                    && currentTotalWeight + accumulatedWeight + weight > limit) {
                break;
            }
            accumulatedWeight += weight;
            consumedCount++;
        }
        return new LimitResult(consumedCount, accumulatedWeight);
    }

    /** Data class to hold the result of the limit calculation. */
    public static final class LimitResult {
        public final int consumedCount;
        public final int accumulatedWeight;

        public LimitResult(int consumedCount, int accumulatedWeight) {
            this.consumedCount = consumedCount;
            this.accumulatedWeight = accumulatedWeight;
        }
    }
}
