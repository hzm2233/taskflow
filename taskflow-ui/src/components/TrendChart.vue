<template>
  <div ref="chartRef" class="trend-chart"></div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import type { ECharts } from 'echarts'
import type { TrendPoint } from '../types/api'

const props = defineProps<{ points: TrendPoint[] }>()
const chartRef = ref<HTMLDivElement>()
let chart: ECharts | null = null

/**
 * 将后端 TrendPoint[] 转换为 ECharts 折线图配置。
 * 成功/失败/超时三条曲线共用日期 x 轴。
 */
function render() {
  if (!chart) {
    return
  }
  chart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['成功', '失败', '超时'], top: 0 },
    grid: { left: 44, right: 24, top: 44, bottom: 32 },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: props.points.map((point) => point.date.slice(5))
    },
    yAxis: { type: 'value', minInterval: 1 },
    series: [
      {
        name: '成功',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        data: props.points.map((point) => point.success),
        itemStyle: { color: '#67c23a' },
        areaStyle: { opacity: 0.08 }
      },
      {
        name: '失败',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        data: props.points.map((point) => point.failed),
        itemStyle: { color: '#f56c6c' }
      },
      {
        name: '超时',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        data: props.points.map((point) => point.timeout),
        itemStyle: { color: '#e6a23c' }
      }
    ]
  })
}

function resize() {
  chart?.resize()
}

onMounted(() => {
  if (chartRef.value) {
    chart = echarts.init(chartRef.value)
    render()
    window.addEventListener('resize', resize)
  }
})

watch(() => props.points, render, { deep: true })

onBeforeUnmount(() => {
  window.removeEventListener('resize', resize)
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.trend-chart {
  width: 100%;
  height: 320px;
}
</style>
