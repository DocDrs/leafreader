package app.leafreader.fulllegado.data.entities.rule
open class BookListRule {var bookList:String?=null;var name:String?=null;var author:String?=null;var bookUrl:String?=null;var coverUrl:String?=null;var intro:String?=null;var kind:String?=null;var wordCount:String?=null;var lastChapter:String?=null}
class BookInfoRule {var init:String?=null;var name:String?=null;var author:String?=null;var tocUrl:String?=null;var coverUrl:String?=null;var intro:String?=null;var kind:String?=null;var wordCount:String?=null;var lastChapter:String?=null;var canReName:String?=null;var downloadUrls:String?=null}
class TocRule {var preUpdateJs:String?=null;var chapterList:String?=null;var chapterName:String?=null;var chapterUrl:String?=null;var nextTocUrl:String?=null;var isVolume:String?=null;var isVip:String?=null;var isPay:String?=null;var updateTime:String?=null;var formatJs:String?=null}
class ContentRule {var sourceRegex:String?=null;var content:String?=null;var nextContentUrl:String?=null;var replaceRegex:String?=null;var title:String?=null;var webJs:String?=null;var subContent:String?=null;var contentBatch:String?=null}
class ExploreKind
