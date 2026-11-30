package com.ladydriver.app.activities.passenger

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.ladydriver.app.R
import com.ladydriver.app.activities.welcome.WelcomeActivity
import com.ladydriver.app.databinding.ActivityPassengerMainBinding
import com.ladydriver.app.utils.Constants

class PassengerMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureRole("passenger")) return
        binding = ActivityPassengerMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            switchFragment(HomeFragment(), "Home")
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    switchFragment(HomeFragment(), "Home")
                    true
                }
                R.id.nav_planning -> {
                    switchFragment(PlanningFragment(), "Planning")
                    true
                }
                R.id.nav_history -> {
                    switchFragment(HistoryFragment(), "History")
                    true
                }
                R.id.nav_profile -> {
                    switchFragment(ProfileFragment(), "Profile")
                    true
                }
                else -> false
            }
        }
    }

    private fun ensureRole(expected: String): Boolean {
        val role = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, null)
        if (role == expected) return true
        startActivity(Intent(this, WelcomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
        return false
    }

    fun switchToHome() {
        binding.bottomNavigation.selectedItemId = R.id.nav_home
    }

    private fun switchFragment(fragment: Fragment, tag: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
    }
}
