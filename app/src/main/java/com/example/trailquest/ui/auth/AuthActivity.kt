package com.example.trailquest.ui.auth


import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.trailquest.R
import com.example.trailquest.data.Dao


class AuthActivity: AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auth)
        val dao = Dao(this)
        val email = findViewById<EditText>(R.id.etEmail)
        val pass = findViewById<EditText>(R.id.etPass)
        val disp = findViewById<EditText>(R.id.etDisplay)
        findViewById<Button>(R.id.btnLogin).setOnClickListener {
            val u = dao.login(email.text.toString(), pass.text.toString())
            Toast.makeText(this, if (u!=null) "Welcome ${u.displayName}" else "Invalid login", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSignup).setOnClickListener {
            if (dao.signup(email.text.toString(), pass.text.toString(), disp.text.toString()))
                Toast.makeText(this, "Account created", Toast.LENGTH_SHORT).show()
            else Toast.makeText(this, "Email exists", Toast.LENGTH_SHORT).show()
        }
    }
}