package app.leafreader.webbook.isolated

/** Self-authored exact programs only, never community source code. */
object ApprovedWebBookPrograms {
 val library="function qaSuffix(){return '自写规则库。';}"
 val sharedLibrary="function qaRemember(k,v){this.globalThis[k]=v;return this.java.get('requestMarker');} function qaRead(k){return this.globalThis[k]||'';}"
 val importLibrary="function qaImported(s){return '内联库:'+s;}"
 val closureLibrary="var qaState=(function(){var n=0,owner='';return {hit:function(name){if(owner&&owner!==name)throw 'wrong book scope';owner=name;return ++n;},count:function(){return n;}};})(); function qaJoin(parts){return parts.map(function(p){return p.text;}).join('\\n');} var qaHeld=null;function qaHold(api){qaHeld=api;} function qaOld(){return qaHeld.get('calls');}"
 val libraries get()=setOf(library,sharedLibrary,closureLibrary)
 val code=mapOf(
 "object-pack-search" to "var qaTransient='private';java.put('seed','from-search');JSON.parse(result).payload;",
 "object-list-search" to "result.books.filter(function(b){return b.active;}).map(function(b){return {meta:{name:b.name,author:b.author},link:b.path};});",
 "object-pack-details" to "if(java.get('seed')!=='from-search'||typeof qaTransient!=='undefined'||book.author!=='自写作者'||!book.bookUrl)throw 'stage';java.put('calls',String(qaState.hit(book.name)));JSON.parse(result);",
 "object-get-toc" to "if(src.toc!==java.getString('$.toc'))throw 'structured src';src.toc;",
 "object-info-details" to "({toc:result.catalog.path,tags:result.tags.map(function(s){return s.toUpperCase();})});",
 "object-list-toc" to "if(qaState.count()!==1)throw 'closure lost';java.put('calls',String(qaState.hit(book.name)));result.map(function(e){return {meta:{title:e.label},link:e.path};});",
 "object-pack-body" to "qaState.hit(book.name);var d=JSON.parse(result);({parts:d.parts,next:d.next});",
 "object-render-body" to "java.put('calls',String(qaState.count()));java.put('next',result.next);qaJoin(result.parts);",
 "object-next" to "java.get('next');",
 "closure-count" to "qaState.count();",
 "closure-hit" to "qaState.hit(book.name);",
 "closure-capture" to "qaHold(java);'captured';",
 "closure-stale" to "qaOld();",
 "closure-fail" to "qaState.hit(book.name);throw 'self failed stage';",
 "data-identity" to "result",
 "data-getter" to "({get x(){throw 'no accessor export';}})",
 "data-function" to "({f:function(){return 1;}})",
 "data-array-getter" to "var a=[];Object.defineProperty(a,'0',{get:function(){throw 'no accessor export';},enumerable:true});a.length=1;a;",
 "data-array-extra" to "var a=[1];a.extra='not JSON array data';a;",
 "data-prototype" to "var o=Object.create({inherited:1});o.x=2;o;",
 "data-cycle" to "var o={};o.self=o;o;",
 "reference-search" to "var transientOnly='private';qaRemember('phase','search');",
 "reference-read" to "[qaRead('phase'),typeof transientOnly].join('|');",
 "reference-content" to "qaRemember('phase','content');qaRead('phase');",
 "reference-other" to "qaRead('phase');",
 "request-rawkey" to "key",
 "request-key" to "encodeURIComponent(key)",
 "request-page" to "page",
 "request-counter" to "java.put('requestMarker','request-ok'); qaRemember('seen',String((Number(qaRead('seen'))||0)+1)); encodeURIComponent(key)",
 "shared-search" to "var transientOnly='not-shared'; if(typeof globalThis.privateBook!=='undefined')throw 'book leak'; source.put('catalog','shared'); java.put('searchTag','shared'); globalThis.phase='search'; JSON.parse(result).items;",
 "shared-details" to "if(qaRead('phase')!=='search'||typeof transientOnly!=='undefined')throw 'scope'; globalThis.phase='details'; globalThis.privateBook=book.name; java.put('tocBase','/toc'); ({toc:'/toc'});",
 "shared-toc" to "if(qaRead('privateBook')!==book.name||qaRead('phase')!=='details')throw 'book-state'; globalThis.phase='toc'; JSON.parse(result).chapters;",
 "shared-content" to "if(qaRead('phase')!=='toc'&&qaRead('phase')!=='content')throw 'phase'; if(qaRead('privateBook')!==book.name)throw 'book'; globalThis.phase='content'; eval(java.importScript('self:codec')); var d=JSON.parse(result); java.put('next',d.next); qaImported(d.body);",
 "shared-bodyjs" to "JSON.stringify(JSON.parse(result))",
 "shared-next" to "java.get('next');",
 "shared-probe" to "[qaRead('phase'),qaRead('privateBook'),typeof transientOnly,typeof Packages,typeof fetch].join('|');",
 "shared-import-deny" to "java.importScript('https://unapproved.invalid/lib.js');",
 "search" to "source.put('catalog','self'); java.put('searchTag','from-search'); JSON.parse(result).items;",
 "details" to "if(java.get('searchTag')!=='from-search'){throw 'missing search state';} var toc=java.getString('a.toc@href'); java.put('tocBase',toc); java.put('tags',java.getStringList('span.tag@text').join(',')); ({toc:toc});",
 "toc" to "if(java.get('tocBase')!=='/toc'){throw 'missing book state';} java.put('tocSeen','yes'); JSON.parse(result).chapters;",
 "content-lib" to "if(source.get('catalog')!=='self'||java.get('tocSeen')!=='yes'){throw 'missing scope';} var d=JSON.parse(result); if(d.part===1&&java.get('part')!==''){throw 'chapter leaked';} java.put('part',String(d.part)); java.put('next',d.next); java.base64Decode(d.body)+qaSuffix()+JSON.parse(java.ajax('/aux')).suffix;",
 "next" to "java.get('next');",
 "failed-write" to "source.put('catalog','must-not-commit'); java.ajax('/not-in-fixture');",
 "host-probe" to "[typeof Packages,typeof java.lang,typeof java.getClass,typeof book.getClass,typeof source.getClass,typeof fetch,typeof readFile].join(',');"
 )
}
