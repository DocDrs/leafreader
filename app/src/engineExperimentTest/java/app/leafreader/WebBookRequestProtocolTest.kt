package app.leafreader

import app.leafreader.webbook.isolated.Protocol
import org.json.JSONException
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebBookRequestProtocolTest {
    private fun request(resolved: Any) = JSONObject()
        .put("url", "/search?q={{key}}")
        .put("baseUrl", "https://fixture.invalid/")
        .put("key", "自写")
        .put("page", 1)
        .put("resolved", resolved)

    private fun resolved() = JSONObject()
        .put("url", "https://fixture.invalid/search?q=fixture")
        .put("method", "GET")
        .put("headers", JSONObject())
        .put("charset", "UTF-8")
        .put("bodyKind", "none")
        .put("retry", 0)

    @Test fun workerRequestsAcceptNullAndStructuredDescriptors() {
        Protocol.webBookRequest(request(JSONObject.NULL))
        Protocol.webBookRequest(request(resolved()))
    }

    @Test(expected = JSONException::class)
    fun rejectsUnknownKeysInResolvedDescriptor() {
        Protocol.webBookRequest(request(resolved().put("unexpected", true)))
    }

    @Test(expected = JSONException::class)
    fun rejectsNonObjectResolvedDescriptor() {
        Protocol.webBookRequest(request("unvalidated payload"))
    }
}
