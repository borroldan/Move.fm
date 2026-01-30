package com.example.movefm.ui.statistics

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.example.movefm.databinding.FragmentStatisticsBinding
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.RadarData
import com.github.mikephil.charting.data.RadarDataSet
import com.github.mikephil.charting.data.RadarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter

class StatisticsFragment : Fragment() {

    private var _binding: FragmentStatisticsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatisticsBinding.inflate(inflater, container, false)
        val root: View = binding.root

        setupRadarChart()
        setupBarChart()

        return root
    }

    private fun setupRadarChart() {
        val chart = binding.radarChart
        chart.description.isEnabled = false
        chart.webLineWidth = 1f
        chart.webColor = Color.LTGRAY
        chart.webLineWidthInner = 1f
        chart.webColorInner = Color.LTGRAY
        chart.webAlpha = 100

        // Mock Data Points
        // 1. Consistency, 2. Discovery Rate, 3. Variance, 4. Concentration, 5. Replay rate
        val entries = ArrayList<RadarEntry>()
        entries.add(RadarEntry(80f)) // Consistency
        entries.add(RadarEntry(60f)) // Discovery Rate
        entries.add(RadarEntry(70f)) // Variance
        entries.add(RadarEntry(90f)) // Concentration
        entries.add(RadarEntry(50f)) // Replay Rate

        val dataSet = RadarDataSet(entries, "User Stats")
        dataSet.color = Color.rgb(103, 58, 183) // Purple
        dataSet.fillColor = Color.rgb(103, 58, 183)
        dataSet.setDrawFilled(true)
        dataSet.fillAlpha = 180
        dataSet.lineWidth = 2f
        dataSet.isDrawHighlightCircleEnabled = true
        dataSet.setDrawHighlightIndicators(false)

        val data = RadarData(dataSet)
        data.setValueTextSize(8f)
        data.setDrawValues(false)
        data.setValueTextColor(Color.BLACK)

        chart.data = data

        // Configure X Axis (Labels)
        val xAxis = chart.xAxis
        xAxis.textSize = 12f
        xAxis.yOffset = 0f
        xAxis.xOffset = 0f
        xAxis.valueFormatter = IndexAxisValueFormatter(
            listOf("Consistency", "Discovery Rate", "Variance", "Concentration", "Replay Rate")
        )
        xAxis.textColor = Color.BLACK

        // Configure Y Axis
        val yAxis = chart.yAxis
        yAxis.setLabelCount(5, false)
        yAxis.textSize = 9f
        yAxis.axisMinimum = 0f
        yAxis.axisMaximum = 80f
        yAxis.setDrawLabels(false)

        val l = chart.legend
        l.verticalAlignment = Legend.LegendVerticalAlignment.TOP
        l.horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
        l.orientation = Legend.LegendOrientation.HORIZONTAL
        l.setDrawInside(false)
        l.xEntrySpace = 7f
        l.yEntrySpace = 5f
        l.textColor = Color.BLACK
        
        chart.animateXY(1400, 1400, Easing.EaseInOutQuad)
    }

    private fun setupBarChart() {
        val chart = binding.barChart
        chart.description.isEnabled = false
        chart.setDrawGridBackground(false)
        chart.setDrawBarShadow(false)
        chart.setDrawValueAboveBar(true)

        // Mock Data: 5 Artists descending
        val entries = ArrayList<BarEntry>()
        entries.add(BarEntry(0f, 50f)) // Artist 1
        entries.add(BarEntry(1f, 40f)) // Artist 2
        entries.add(BarEntry(2f, 30f)) // Artist 3
        entries.add(BarEntry(3f, 20f)) // Artist 4
        entries.add(BarEntry(4f, 10f)) // Artist 5

        val dataSet = BarDataSet(entries, "Songs Listened")
        dataSet.color = Color.rgb(103, 58, 183) // Purple

        val data = BarData(dataSet)
        data.barWidth = 0.5f

        chart.data = data

        // Configure X Axis (Artist Names)
        val xAxis = chart.xAxis
        xAxis.position = XAxis.XAxisPosition.BOTTOM
        xAxis.setDrawGridLines(false)
        xAxis.granularity = 1f
        xAxis.textColor = Color.BLACK
        xAxis.valueFormatter = IndexAxisValueFormatter(
            listOf("The Weeknd", "Dua Lipa", "Justin Bieber", "Olivia Rodrigo", "Ariana Grande")
        )

        // Configure Y Axis
        chart.axisLeft.textColor = Color.BLACK
        chart.axisRight.isEnabled = false // Disable right axis

        chart.animateY(1500)
        chart.invalidate()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
