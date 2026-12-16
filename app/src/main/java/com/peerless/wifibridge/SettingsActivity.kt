<?xml version="1.0" encoding="utf-8"?>
<ScrollView xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:fillViewport="true">

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="vertical"
        android:padding="20dp">

        <TextView
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="Settings"
            android:textColor="#0288D1"
            android:textSize="24sp"
            android:textStyle="bold" />

        <!-- Hotspot / Wi-Fi Direct Config -->
        <TextView
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginTop="16dp"
            android:text="Hotspot / Wi-Fi Direct Configuration"
            android:textColor="#0288D1"
            android:textSize="14sp"
            android:textStyle="bold" />

        <EditText
            android:id="@+id/etSsid"
            android:layout_width="match_parent"
            android:layout_height="50dp"
            android:layout_marginTop="8dp"
            android:background="@android:drawable/edit_text"
            android:hint="Wi-Fi Name (SSID)"
            android:inputType="text"
            android:paddingHorizontal="12dp" />

        <EditText
            android:id="@+id/etPassword"
            android:layout_width="match_parent"
            android:layout_height="50dp"
            android:layout_marginTop="8dp"
            android:background="@android:drawable/edit_text"
            android:hint="Password (Min 8 characters)"
            android:inputType="textVisiblePassword"
            android:paddingHorizontal="12dp" />

        <Button
            android:id="@+id/btnSaveWifiConfig"
            android:layout_width="match_parent"
            android:layout_height="48dp"
            android:layout_marginTop="8dp"
            android:backgroundTint="#03A9F4"
            android:text="Save Name &amp; Password"
            android:textColor="#FFFFFF" />

        <View
            android:layout_width="match_parent"
            android:layout_height="1dp"
            android:layout_marginVertical="16dp"
            android:background="#33888888" />

        <com.google.android.material.switchmaterial.SwitchMaterial
            android:id="@+id/swNightMode"
            android:layout_width="match_parent"
            android:layout_height="52dp"
            android:text="Night Mode"
            android:textSize="16sp" />

        <com.google.android.material.switchmaterial.SwitchMaterial
            android:id="@+id/swDeviceLock"
            android:layout_width="match_parent"
            android:layout_height="52dp"
            android:text="Enable Device Lock Security"
            android:textSize="16sp" />

        <com.google.android.material.switchmaterial.SwitchMaterial
            android:id="@+id/swShizuku"
            android:layout_width="match_parent"
            android:layout_height="52dp"
            android:text="Shizuku Access (Priority Mode)"
            android:textSize="16sp" />

        <com.google.android.material.switchmaterial.SwitchMaterial
            android:id="@+id/swWifiDirect"
            android:layout_width="match_parent"
            android:layout_height="52dp"
            android:text="Wi-Fi Direct (Fallback Mode)"
            android:textSize="16sp" />

        <View
            android:layout_width="match_parent"
            android:layout_height="1dp"
            android:layout_marginVertical="16dp"
            android:background="#33888888" />

        <TextView
            android:id="@+id/tvAppVersion"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="App Version: 1.0.0"
            android:textSize="16sp" />

        <View
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:layout_weight="1" />

        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="20dp"
            android:gravity="center"
            android:text="Build by PEERLESS"
            android:textColor="#757575"
            android:textSize="13sp"
            android:textStyle="bold" />

    </LinearLayout>
</ScrollView>
