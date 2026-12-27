import cn.maple.maple_event_helper.daily.*
import cn.maple.maple_event_helper.mcp.*

fun main(){
    check(!worldAllowed("team_exit","team.confirm_leave",null))
    check(worldAllowed("team_exit","team.confirm_leave","team.leave"))
    check(!worldAllowed("start_single","team.confirm_leave","team.leave"))
    val leader=BasicDaily()
    check(leader.confirmLeave()==null)
    leader.sent(leader.decide(true,true,314,false,true,false,false)!!)
    check(leader.decide(true,true,314,false,true,false,false)==null)
    leader.sent(leader.confirmLeave()!!)
    check(leader.confirmLeave()==null)
    check(leader.decide(true,true,null,true,true,false,false)?.next==BasicDaily.Stage.DAILY)
    check(worldAllowed("grouped","team.leave",null))
    check(!worldAllowed("solo","team.leave",null))
    check(!worldAllowed("shortcut","daily.execute",null))
    check(worldAllowed("shortcut","daily.execute","daily.open"))
    check(!worldAllowed("start_multi","daily.confirm","team.leave"))
    check(worldAllowed("start_multi","daily.confirm","daily.execute"))
    check(!worldAllowed("settings","account.exit",null))
    check(!worldAllowed("unknown","menu.open",null))
    val emulator=GameLayout(1280,720)
    check(emulator.supported && emulator.x(GameLayout.Anchor.LEFT,117)==98)
    check(emulator.x(GameLayout.Anchor.RIGHT,1792)==1173)
    check(emulator.x(GameLayout.Anchor.CENTER,1138)==788)
    check(emulator.y(324)==270 && !GameLayout(720,1280).supported)
    check(GameLayout(2712,1220).x(GameLayout.Anchor.CENTER,960)==1356)
    for(grouped in listOf(true,false)){
        val script=BasicDaily()
        fun next(team:Boolean=false,y:Int?=null,solo:Boolean=false,run:Boolean=false,dialog:Boolean=false)=
            script.decide(!dialog,team,y,solo,true,run,dialog)
        check(next(dialog=true)==null)
        check(next(run=true)!!.x==117)
        script.sent(next()!!)
        check(next()==null && next(true,470,true)==null)
        if(grouped){
            script.sent(next(true,470)!!)
            check(next(true,470)==null && next(run=true)==null)
        }
        script.sent(next(true,solo=true)!!)
        check(next()==null && next(dialog=true)==null)
        script.sent(next(run=true)!!)
        check(next(run=true)==null)
        script.sent(next(dialog=true)!!)
        check(next(dialog=true)==null)
    }
    for(scene in listOf("unknown","commission","offer")){
        for(name in listOf("screenshot","get_ui_tree")){
            check(sceneAccess(scene,name,false)==SceneAccess.DISABLED)
            check(sceneAccess(scene,name,true)==SceneAccess.PREVIEW)
        }
        for(name in listOf("tap","swipe","back","home")){
            check(sceneAccess(scene,name,true)==SceneAccess.NO_ACTION)
        }
    }
    for(scene in listOf("login","server","privacy","settings","qq_list","exit_confirm","new")){
        check(sceneAccess(scene,"screenshot",true)==SceneAccess.PRIVATE)
    }
    check(sceneAccess("home","screenshot",false)==SceneAccess.NORMAL)
    println("Game preview gates and private scenes: OK")
    val w=CaptureWindow(1,2,3,"maple",2712,1220)
    val changed=w.copy(version=3)
    for(name in listOf("screenshot","get_ui_tree")){
        check(w.canRecapture(name,changed,0))
        check(!w.canRecapture(name,changed,1))
        for(other in listOf(null,w,changed.copy(session=2),changed.copy(epoch=1),changed.copy(app="practice"),
            changed.copy(id=4),changed.copy(w=1220,h=2712))){
            check(!w.canRecapture(name,other,0))
        }
    }
    for(name in listOf("tap","swipe","back","home","run_skill")){
        check(!w.canRecapture(name,changed,0))
    }
    println("Window changes: bounded observation only, no gesture retries: OK")
    check(insideBoard(1792,46) && !insideBoard(0,46) && !insideBoard(1280,852))
    check(stepMatches("menu","menu","0123","1234","4567","6789"))
    check(!stepMatches("menu","home","0123","0123","4567","4567"))
    check(!stepMatches("menu","menu","0123","ffff","4567","4567"))
    check(!stepMatches("unknown","unknown","0123","0123","4567","6789"))
    check(resultMatches("unknown","unknown","0123","1234"))
    check(!resultMatches("unknown","unknown","0123","89ab"))
    check(!resultMatches("home","menu","0123","0123"))
    check(!resultMatches("unknown","unknown","",""))
    check(!resultMatches("unknown","unknown","zzzz","0123"))
    println("Script gesture bounds, target and result verification: OK")
    check(decide(Phase.ENTER,"home",false).next==Phase.IDENTIFY)
    check(decide(Phase.IDENTIFY,"settings",false).kind=="role")
    check(decide(Phase.OPEN,"home",true).next==Phase.STARTING)
    check(decide(Phase.STARTING,"daily",false).kind=="unknown")
    for (id in listOf("start_single","start_multi")){
        check(decide(Phase.STARTING,id,true).next==Phase.RUNNING)
        check(decide(Phase.ENTER,id,true).kind=="unknown")
    }
    for (id in listOf("progress","commission","home","weekly","unknown","exit_confirm")){
        val a=decide(Phase.RUNNING,id,true)
        check(a.next==Phase.RUNNING && a.kind in setOf("unknown","hold"))
    }
    for(phase in Phase.values()){
        check(decide(phase,"qq_grant",true).kind=="pause")
        check(decide(phase,"privacy",true).kind=="pause")
        check(decide(phase,"completed",false).kind!="complete")
    }
    check(decide(Phase.RUNNING,"completed",true).next==Phase.FINISH)
    check(decide(Phase.FINISH,"home",true).next==Phase.LEAVING)
    check(decide(Phase.LEAVING,"exit_confirm",true).next==Phase.NEXT)
    check(decide(Phase.NEXT,"login",false,true).kind=="desktop")
    check(decide(Phase.NEXT,"login",false,false).next==Phase.ENTER)
    val watch=Watch()
    check(!watch.expired(true,100));check(!watch.expired(true,30099))
    check(watch.expired(true,30100));check(!watch.expired(false,30101))
    check(!watch.expired(true,30200))
    check(findMatch("1111",listOf("ffff","1111","5555"),0.6,0.2)==1)
    check(findMatch("1111",listOf("1111","1111"),0.6,0.2)==null)
    println("Daily transitions, unknown timeout, identity ambiguity: OK")
}
