package com.example.movefm

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.movefm.databinding.ActivityRegistrationBinding
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.auth.FirebaseAuth

class RegistrationActivity : AppCompatActivity() {
    private lateinit var binding : ActivityRegistrationBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db : DatabaseReference

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding= ActivityRegistrationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()

        binding.btnRigis.setOnClickListener {
            var name=binding.ed1.text.toString()
            var email=binding.ed4.text.toString()
            var username=binding.ed2.text.toString()
            var password=binding.ed3.text.toString()

            if(name.isNotEmpty() && email.isNotEmpty() && username.isNotEmpty() && password.isNotEmpty()) {
                auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        db = FirebaseDatabase.getInstance().getReference("Users")
                        // Don't save password in database for security
                        val user = Users(name, username, email, "********") 
                        // Use UID as key instead of username for better structure
                        val uid = auth.currentUser?.uid
                        if (uid != null) {
                            db.child(uid).setValue(user).addOnSuccessListener {
                                Toast.makeText(this@RegistrationActivity, "Account registered successfully", Toast.LENGTH_SHORT).show()
                                val intent = Intent(this@RegistrationActivity, LoginActivity::class.java)
                                startActivity(intent)
                                finish()
                                
                                binding.ed1.text.clear()
                                binding.ed2.text.clear()
                                binding.ed3.text.clear()
                                binding.ed4.text.clear()
                            }
                        }
                    } else {
                        var ad = AlertDialog.Builder(this)
                        ad.setTitle("Message")
                        ad.setMessage("Account not registered: ${task.exception?.message}")
                        ad.setPositiveButton("Ok", null)
                        ad.show()
                    }
                }
            }else{
                Toast.makeText(this, "All fields required!", Toast.LENGTH_SHORT).show()
            }
        }
        binding.loginLink.setOnClickListener {
            val intent=Intent(this,LoginActivity::class.java)
            startActivity(intent)
        }
    }
}
