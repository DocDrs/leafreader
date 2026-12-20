package app.leafreader.data

import app.leafreader.legadocore.value.*

/** App error/selector adapter for the single shared bounded value language. No JavaScript evaluator. */
internal object PureExpression {
    private inline fun<T> mapped(block:()->T):T=try{block()}catch(e:ExpressionFailure){
        if(e.diagnostic=="LG_RULE_UNSUPPORTED")ruleError(e.message.orEmpty())
        throw SourceProblem(if(e.diagnostic=="LG_EXPR_LIMIT")FailureKind.UNSUPPORTED else FailureKind.PROTOCOL,e.message.orEmpty(),diagnostic=e.diagnostic)
    }
    private val selectors=object:SelectorBackend {
        override fun cost(document:Any)=if(document is BasicRule.Html)document.element.getAllElements().size/10 else document.toString().length/100
        override fun validate(rule:String,core:Boolean){if(ValueRule.dynamic(rule))ruleError("表达式：不支持的语法或能力");if(core)GplRule.validate(rule,"静态选择指令")else BasicRule.validate(rule,"静态选择指令")}
        override fun select(document:Any,rule:String,baseUrl:String,multiple:Boolean,core:Boolean):Any?=if(core){if(multiple)GplRule.strings(document,rule)else GplRule.value(document,rule,baseUrl=baseUrl)}else if(multiple)BasicRule.values(document,rule)else BasicRule.value(document,rule,baseUrl)
    }
    class Plan internal constructor(private val plan:BoundedExpression.Plan) {
        val dependencies get()=plan.dependencies
        val encodedOutput get()=plan.encodedOutput
        fun audit()=plan.audit()
        fun evaluate(result:Any?=null,baseUrl:String="",key:String="",page:Int=1,document:Any?=null,sourceUrl:String=""):Any?=mapped{plan.evaluate(result,baseUrl,key,page,document,sourceUrl)}
    }
    fun compile(code:String,field:String="规则",allowed:Set<String> = setOf("result","baseUrl"),coreSelectors:Boolean=false):Plan=mapped{Plan(BoundedExpression.compile(code,field,allowed,coreSelectors,selectors))}
    fun str(value:Any?):String=mapped{BoundedExpression.str(value)}
    fun external(value:Any?):Any?=mapped{BoundedExpression.external(value)}
    fun validText(value:String):String=mapped{BoundedExpression.validText(value)}
}
