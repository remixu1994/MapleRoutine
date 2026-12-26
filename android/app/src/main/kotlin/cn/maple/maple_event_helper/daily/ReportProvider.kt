package cn.maple.maple_event_helper.daily

import android.content.*
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReportProvider:ContentProvider(){
    override fun onCreate()=true
    override fun getType(uri:Uri)="application/zip"
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,order:String?)=null
    override fun insert(uri:Uri,values:ContentValues?)=null
    override fun delete(uri:Uri,selection:String?,args:Array<out String>?)=0
    override fun update(uri:Uri,values:ContentValues?,selection:String?,args:Array<out String>?)=0
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
        val store=DailyStore(requireNotNull(context))
        check(mode=="r" && uri.path=="/report" && store.usb)
        return openPipeHelper(uri,"application/zip",null,store.logs){fd,_,_,_,dir->
            ZipOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(fd)).use { zip ->
                dir?.listFiles()?.filter{it.name=="events.txt" || it.name.matches(Regex("scene-[0-9]+[.]png"))}?.forEach{
                    zip.putNextEntry(ZipEntry(it.name));it.inputStream().use{src->src.copyTo(zip)};zip.closeEntry()
                }
            }
        }
    }
}
