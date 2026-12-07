package concurrent_reservation_service.security;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;
class ApiKeyFilterTest {
    private static final String KEY="unit-test-only-key-1234567890";
    private MockHttpServletResponse request(String method,String path,String key,boolean expectedPass) throws Exception {
        var req=new MockHttpServletRequest(method,path);if(key!=null)req.addHeader("X-API-Key",key);
        var res=new MockHttpServletResponse();var chain=new MockFilterChain();
        new ApiKeyFilter(KEY).doFilter(req,res,chain);
        assertEquals(expectedPass,chain.getRequest()!=null);return res;
    }
    @Test void publicAvailabilityReadableWithoutCredentials() throws Exception {
        for(String path:new String[]{"/api/appointments","/api/release","/api/availability"})request("GET",path,null,true);
    }
    @Test void writesAndPrivateReadsRequireKey() throws Exception {
        for(String[] operation:new String[][]{{"POST","/api/reservations"},{"DELETE","/api/reservations/id"},{"GET","/api/reservations"},{"GET","/api/waitlist"},{"GET","/api/notifications"}})
            assertEquals(401,request(operation[0],operation[1],null,false).getStatus());
    }
    @Test void invalidKeyRejectedWithGenericResponse() throws Exception {
        var res=request("POST","/api/waitlist","wrong",false);assertEquals(401,res.getStatus());assertFalse(res.getContentAsString().contains(KEY));
    }
    @Test void validKeyAllowsProtectedRequest() throws Exception { request("POST","/api/reservations",KEY,true); }
    @Test void weakConfigurationFailsClosed() { assertThrows(IllegalArgumentException.class,()->new ApiKeyFilter("")); }
}
