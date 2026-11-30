package com.evisual.app;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(EvisualPlugin.class);
        super.onCreate(savedInstanceState);
        // Evisual ya ajusta sus tamaños; si Android agranda la letra del sistema, la barra superior se encima.
        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().getSettings().setTextZoom(100);
        }
    }
}
