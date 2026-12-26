package com.nimra.ai;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

/** Gemini key, model name and wake-word switch. Saved only on this phone. */
public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        final EditText key = findViewById(R.id.editKey);
        final EditText model = findViewById(R.id.editModel);
        final SwitchCompat wake = findViewById(R.id.switchWake);

        key.setText(Prefs.apiKey(this));
        model.setText(Prefs.model(this));
        wake.setChecked(Prefs.requireWake(this));

        findViewById(R.id.btnSave).setOnClickListener(v -> {
            Prefs.setApiKey(this, key.getText().toString());
            Prefs.setModel(this, model.getText().toString());
            Prefs.setRequireWake(this, wake.isChecked());
            Toast.makeText(this, "Save ho gaya.", Toast.LENGTH_SHORT).show();
            finish();
        });
    }
}
