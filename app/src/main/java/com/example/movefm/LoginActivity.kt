package com.example.movefm

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.movefm.databinding.ActivityLoginBinding
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {
    private lateinit var bind : ActivityLoginBinding
    private lateinit var db:DatabaseReference
    var username:String=""
    var password:String=""
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bind= ActivityLoginBinding.inflate(layoutInflater)
        setContentView(bind.root)
        
        auth = FirebaseAuth.getInstance()

        bind.regisLink.setOnClickListener {
            val intent= Intent(this,RegistrationActivity::class.java)
            startActivity(intent)
        }
       bind.btnLogin.setOnClickListener{
           username=bind.logtxt.text.toString() // This is actually email now based on layout change
           password=bind.ed3.text.toString()
           if(username.isNotEmpty() && password.isNotEmpty()){
               loginUser(username, password)
           }else{
               Toast.makeText(this,"Please fill all fields",Toast.LENGTH_SHORT).show()
           }
       }
    }

    private fun loginUser(email: String, pass: String) {
        auth.signInWithEmailAndPassword(email, pass).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val uid = auth.currentUser?.uid
                if (uid != null) {
                    db = FirebaseDatabase.getInstance().getReference("Users")
                    db.child(uid).get().addOnSuccessListener {
                        if (it.exists()){
                            var name:String=it.child("name").value.toString()
                            
                            val intent = Intent(this, MainActivity::class.java)
                            intent.putExtra("name", name)
                            startActivity(intent)
                            finish()
                        }
                    }
                }
            } else {
                Toast.makeText(this, "Failed to login: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
