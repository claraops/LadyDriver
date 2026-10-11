package com.ladydriver.app.activities.admin

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.ladydriver.app.databinding.ActivityAdminDriverDetailBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class AdminDriverDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminDriverDetailBinding
    private val repository = FirebaseRepository()
    private var driverId: String = ""

    private val tabTitles = listOf("Infos", "Documents", "Vehicule", "Courses", "Avis", "Finances", "Paie")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDriverDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        driverId = intent.getStringExtra("driver_id") ?: ""

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        loadDriverName()
        setupViewPager()
    }

    private fun loadDriverName() {
        lifecycleScope.launch {
            val user = repository.getUserForDriver(driverId)
            if (user != null) {
                supportActionBar?.title = "${user.prenom} ${user.nom}"
            }
        }
    }

    private fun setupViewPager() {
        val adapter = DriverDetailPagerAdapter(this, driverId)
        binding.viewPager.adapter = adapter

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            tab.text = tabTitles[position]
        }.attach()
    }

    class DriverDetailPagerAdapter(
        activity: AppCompatActivity,
        private val driverId: String
    ) : FragmentStateAdapter(activity) {

        override fun getItemCount() = 7

        override fun createFragment(position: Int): Fragment {
            return when (position) {
                0 -> AdminDriverInfoFragment.newInstance(driverId)
                1 -> AdminDriverDocumentsFragment.newInstance(driverId)
                2 -> AdminDriverVehicleFragment.newInstance(driverId)
                3 -> AdminDriverRidesFragment.newInstance(driverId)
                4 -> AdminDriverReviewsFragment.newInstance(driverId)
                5 -> AdminDriverFinanceFragment.newInstance(driverId)
                6 -> AdminDriverPayrollFragment.newInstance(driverId)
                else -> AdminDriverInfoFragment.newInstance(driverId)
            }
        }
    }
}
