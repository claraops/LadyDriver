package com.ladydriver.app.activities.driver

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityDriverMainBinding

class DriverMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    private fun switchFragment(fragment: Fragment, tag: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
    }
}
