package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class CourseOrderTest {
    @Test
    fun stableOnSecondDevice() {
        val id = "3a106fa8-7165-4672-8470-2e83be8e6c2e"
        listOf("10","120","3201","32401","243501").forEachIndexed { n,x ->
            assertEquals(x,displayOrder(id,"t:12.3",n+2).joinToString(""))
        }
        for (size in 2..6) {
            val orders=(0..249).map { displayOrder(id,"e:1:"+it,size) }
            assertTrue(orders.all { it.sorted()==(0 until size).toList() })
            assertEquals(size,orders.map{it[0]}.distinct().size)
        }
    }
}
