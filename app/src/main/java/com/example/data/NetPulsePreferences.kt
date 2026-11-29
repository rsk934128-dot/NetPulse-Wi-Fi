package com.example.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

internal val Context.netPulseDataStore by preferencesDataStore(name = "netpulse_preferences")
