package cn.maple.maple_event_helper.mcp

// Catalogue entries alone never grant permission to dispatch a gesture.
internal fun worldAllowed(page:String,id:String,prior:String?):Boolean = when(id){
    "team.open" -> page=="home" || page=="shortcut"
    "team.leave" -> page=="grouped"
    "team.confirm_leave" -> page=="team_exit" && prior=="team.leave"
    "daily.open" -> page=="solo"
    "daily.execute" -> page=="shortcut" && prior=="daily.open"
    "daily.start" -> page=="daily" && prior=="daily.open"
    "daily.confirm" -> page in setOf("start_single","start_multi") && prior in setOf("daily.execute","daily.start")
    "daily.done" -> page=="completed"
    "menu.open" -> page in setOf("home","shortcut","grouped","solo")
    else -> false
}
