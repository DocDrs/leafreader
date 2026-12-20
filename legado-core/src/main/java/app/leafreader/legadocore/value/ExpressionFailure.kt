package app.leafreader.legadocore.value
/** No source text, host object or transport is retained in a failed value instruction. */
class ExpressionFailure(val diagnostic:String,message:String):IllegalArgumentException(message)
/** Explicit caller-owned selector binding; absent in the isolated pure-value path. */
interface SelectorBackend {
 fun cost(document:Any):Int
 fun validate(rule:String,core:Boolean)
 fun select(document:Any,rule:String,baseUrl:String,multiple:Boolean,core:Boolean):Any?
}
