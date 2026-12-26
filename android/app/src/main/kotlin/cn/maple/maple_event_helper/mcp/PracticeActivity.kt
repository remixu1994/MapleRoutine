package cn.maple.maple_event_helper.mcp

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

class PracticeActivity:Activity(){
    companion object {
        var visible=false
            private set
        private var current:PracticeActivity?=null
        val focused get()=current?.hasWindowFocus()==true
        // Normalised centres measured after Android has applied screen insets.
        fun targets(width:Int,height:Int):Map<String,Double>{
            val a=current?:return emptyMap()
            fun centre(view:View):Pair<Double,Double>{
                val origin=IntArray(2)
                view.getLocationOnScreen(origin)
                return (origin[0]+view.width*.5)/width to (origin[1]+view.height*.5)/height
            }
            val button=centre(a.button)
            val slider=centre(a.slider)
            val span=(a.slider.width-a.slider.paddingLeft-a.slider.paddingRight).toDouble()/width
            return mapOf("button_x" to button.first,"button_y" to button.second,
                "slider_y" to slider.second,"slider_start" to slider.first-span*.3,"slider_end" to slider.first+span*.3)
        }
    }
    private lateinit var button:Button
    private lateinit var slider:SeekBar
    override fun onResume(){super.onResume();visible=true;current=this}
    override fun onPause(){visible=false;current=null;PhoneActions.invalidate();super.onPause()}
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val gap=(24*resources.displayMetrics.density).toInt()
        val box=LinearLayout(this).apply{
            gravity=Gravity.CENTER
            orientation=LinearLayout.VERTICAL
            setPadding(gap,gap,gap,gap)
            setBackgroundColor(0xff17182f.toInt())
        }
        fun label(value:String)=TextView(this).apply{
            text=value;textSize=19f;gravity=Gravity.CENTER;setPadding(0,gap/2,0,gap/2)
            box.addView(this)
        }
        label("Hermes  ·  操作练习")
        var count=0
        val counter=label("点击 0 次")
        box.addView(Button(this).apply{
            button=this
            text="点我一次";setOnClickListener{counter.text="点击 ${++count} 次"}
        },-1,-2)
        val position=label("向右滑动  ·  20%")
        box.addView(SeekBar(this).apply{
            slider=this
            progress=20
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(bar:SeekBar,n:Int,user:Boolean){position.text="向右滑动  ·  $n%"}
                override fun onStartTrackingTouch(bar:SeekBar){}
                override fun onStopTrackingTouch(bar:SeekBar){}
            })
        },-1,-2)
        setContentView(box)
    }
}
