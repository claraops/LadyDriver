package com.ladydriver.app.activities.passenger

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityPassengerMainBinding

class PassengerMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPassengerMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    private fun switchFragment(fragment: Fragment, tag: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
    }
}
