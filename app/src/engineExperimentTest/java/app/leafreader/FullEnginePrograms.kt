package app.leafreader

/** Self-authored exact programs only, never community source code. */
internal object FullEnginePrograms {
 val library="function qaSuffix(){return '自写规则库。';}"
 val code=mapOf(
 "search" to "source.put('catalog','self'); java.put('searchTag','from-search'); JSON.parse(result).items;",
 "details" to "if(java.get('searchTag')!=='from-search'){throw 'missing search state';} var toc=java.getString('a.toc@href'); java.put('tocBase',toc); java.put('tags',java.getStringList('span.tag@text').join(',')); ({toc:toc});",
 "toc" to "if(java.get('tocBase')!=='/toc'){throw 'missing book state';} java.put('tocSeen','yes'); JSON.parse(result).chapters;",
 "content-lib" to "if(source.get('catalog')!=='self'||java.get('tocSeen')!=='yes'){throw 'missing scope';} var d=JSON.parse(result); if(d.part===1&&java.get('part')!==''){throw 'chapter leaked';} java.put('part',String(d.part)); java.put('next',d.next); java.base64Decode(d.body)+qaSuffix()+JSON.parse(java.ajax('/aux')).suffix;",
 "next" to "java.get('next');",
 "failed-write" to "source.put('catalog','must-not-commit'); java.ajax('/not-in-fixture');",
 "host-probe" to "[typeof Packages,typeof java.lang,typeof java.getClass,typeof book.getClass,typeof source.getClass,typeof fetch,typeof readFile].join(',');"
 )
}
