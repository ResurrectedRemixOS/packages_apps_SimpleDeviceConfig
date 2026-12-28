/*
 * SPDX-FileCopyrightText: 2020 The Proton AOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.protonaosp.deviceconfig;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.DeviceConfig;
import android.util.Log;

import java.util.HashSet;
import java.util.Set;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "SimpleDeviceConfig";
    private static final String PREFS_NAME = "simple_device_config";
    private static final String KEY_MANAGED_OVERRIDES = "managed_overrides";

    @Override
    public void onReceive(Context context, Intent intent) {
        new Thread(() -> {
            Log.i(TAG, "Updating device config at boot");
            updateDefaultConfigs(context);
        }).start();
    }

    private void updateDefaultConfigs(Context context) {
        Set<String> applied = new HashSet<>();
        updateConfig(context, R.array.configs_base, applied);
        updateConfig(context, R.array.configs_device, applied);
        pruneRemovedOverrides(context, applied);
    }

    private void updateConfig(Context context, int configArray, Set<String> applied) {
        // Set current properties and pin them as local overrides so Play services
        // namespace syncs cannot wipe ROM-managed flags (e.g. Now Playing, At a Glance).
        String[] rawProperties = context.getResources().getStringArray(configArray);
        for (String property : rawProperties) {
            // Format: namespace/key=value
            String[] kv = property.split("=", 2);
            String fullKey = kv[0];
            String[] nsKey = fullKey.split("/", 2);
            if (nsKey.length < 2) {
                continue;
            }

            String namespace = nsKey[0];
            String key = nsKey[1];
            String value = kv.length > 1 ? kv[1] : "";

            try {
                DeviceConfig.setProperty(namespace, key, value, true);
                DeviceConfig.setLocalOverride(namespace, key, value);
                applied.add(namespace + ":" + key);
            } catch (Throwable t) {
                Log.w(TAG, "Unable to set DeviceConfig " + fullKey, t);
            }
        }
    }

    private void pruneRemovedOverrides(Context context, Set<String> applied) {
        try {
            Context dpContext = context.createDeviceProtectedStorageContext();
            SharedPreferences prefs = dpContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> previous = prefs.getStringSet(KEY_MANAGED_OVERRIDES, null);
            if (previous != null) {
                for (String entry : previous) {
                    if (!applied.contains(entry)) {
                        String[] nsKey = entry.split(":", 2);
                        if (nsKey.length == 2) {
                            DeviceConfig.clearLocalOverride(nsKey[0], nsKey[1]);
                        }
                    }
                }
            }
            prefs.edit().putStringSet(KEY_MANAGED_OVERRIDES, applied).apply();
        } catch (Throwable t) {
            Log.w(TAG, "Unable to prune stale DeviceConfig overrides", t);
        }
    }
}
