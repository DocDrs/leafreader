package app.leafreader.data

import app.leafreader.webbook.isolated.WebBookKernel
import org.json.*
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files

/** Caller holds the shared source lock. Journal is the commit point; readers replay before opening cache. */
internal class WebBookCacheTransactions(private val root:File) {
 private val stage=File(root,".stage-transaction-v1")
 private val journal=File(root,".stage-commit-v1.json")
 private fun target(relative:String):File {
  require(relative=="source-state.json"||relative.matches(Regex("[a-f0-9]{64}/(book\\.json|toc\\.json|chapter-[a-f0-9]{64}\\.json|complete)")))
  return File(root,relative).also{require(it.canonicalPath.startsWith(root.canonicalPath+File.separator))}
 }
 private fun durable(file:File,text:String){FileOutputStream(file).use{it.write(text.toByteArray());it.fd.sync()}}
 fun recover(valid:(String?,Long?)->Boolean) {
  require(!Files.isSymbolicLink(stage.toPath())&&!Files.isSymbolicLink(journal.toPath()))
  if(!journal.exists()){if(stage.exists())check(stage.deleteRecursively());return}
  check(journal.length()<=128*1024);val j=WebBookKernel.parse(journal.readText());val book=if(j.isNull("book"))null else j.getString("book");val epoch=if(j.isNull("epoch"))null else j.getLong("epoch")
  if(!valid(book,epoch)){check(journal.delete());if(stage.exists())check(stage.deleteRecursively());return}
  require(book==null&&epoch==null||book?.matches(Regex("lg:[a-f0-9]{64}"))==true&&epoch!=null&&epoch>=0)
  val rows=j.getJSONArray("files");require(rows.length() in 1..256);val targets=(0 until rows.length()).map{index->val row=rows.getJSONObject(index);require(row.getString("part")=="$index");target(row.getString("target"))}
  require(targets.distinct().size==targets.size)
  var total=0L
  // Validate the entire durable set before applying any further rename.
  for(i in targets.indices){val row=rows.getJSONObject(i);val part=File(stage,"$i");val candidate=if(part.exists())part else targets[i];val expected=row.getString("sha256");require(expected.matches(Regex("[a-f0-9]{64}")));require(!Files.isSymbolicLink(candidate.toPath()));check(candidate.isFile&&candidate.length()<=2*1024*1024);total+=candidate.length();check(total<=8*1024*1024&&digest(candidate.readText())==expected){"Committed cache transaction is incomplete"}}
  for(i in targets.indices){val part=File(stage,"$i");val dest=targets[i];if(part.exists()){check(dest.parentFile!!.exists()||dest.parentFile!!.mkdirs());check(part.renameTo(dest))}}
  check(journal.delete());if(stage.exists())check(stage.deleteRecursively())
 }
 fun publish(writes:Map<File,String>,book:String?,epoch:Long?,checkLive:()->Unit) {
  require(writes.size in 1..256&&writes.values.sumOf{it.toByteArray().size}<=8*1024*1024)
  check(!journal.exists());require(!Files.isSymbolicLink(stage.toPath()));if(stage.exists())check(stage.deleteRecursively());check(stage.mkdirs())
  try {
   val rows=JSONArray();writes.entries.forEachIndexed{i,(file,text)->
    checkLive();require(text.toByteArray().size<=2*1024*1024);val relative=file.relativeTo(root).path;require(target(relative)==file);durable(File(stage,"$i"),text);rows.put(JSONObject().put("target",relative).put("part","$i").put("sha256",digest(text)))
   }
   checkLive();val manifest=JSONObject().put("book",book?:JSONObject.NULL).put("epoch",epoch?:JSONObject.NULL).put("files",rows).toString();require(manifest.toByteArray().size<=128*1024)
   val temp=File(root,".stage-commit-v1.tmp");durable(temp,manifest);checkLive();check(temp.renameTo(journal))
   // No suspension/cancellation after commit. Partial renames are recovered on the next open.
   recover{_,_->true}
  }finally{if(!journal.exists()&&stage.exists())check(stage.deleteRecursively());File(root,".stage-commit-v1.tmp").delete()}
 }
}
