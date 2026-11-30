package com.ladydriver.app.activities.driver

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.ladydriver.app.R
import com.ladydriver.app.activities.welcome.WelcomeActivity
import com.ladydriver.app.databinding.ActivityDriverMainBinding
import com.ladydriver.app.utils.Constants

class DriverMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureRole("driver")) return
        binding = ActivityDriverMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            switchFragment(DriverHomeFragment(), "Home")
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    switchFragment(DriverHomeFragment(), "Home")
                    true
                }
                R.id.nav_rides -> {
                    switchFragment(DriverRidesFragment(), "Rides")
                    true
                }
                R.id.nav_earnings -> {
                    switchFragment(DriverEarningsFragment(), "Earnings")
                    true
                }
                R.id.nav_documents -> {
                    switchFragment(DriverDocumentsFragment(), "Documents")
                    true
                }
                R.id.nav_profile -> {
                    switchFragment(DriverProfileFragment(), "Profile")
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

    private fun switchFragment(fragment: Fragment, tag: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
    }
}
