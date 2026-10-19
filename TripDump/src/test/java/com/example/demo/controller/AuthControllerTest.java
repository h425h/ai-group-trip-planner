package com.example.demo.controller;

import com.example.demo.model.User;
import com.example.demo.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    @Test void successfulOtpRotatesSessionAndSetsUser() {
        var codes=mock(LoginCodeService.class);
        var user=User.builder().id(8L).email("test@example.com").build();
        when(codes.verifyCode("test@example.com","123456")).thenReturn(user);
        var controller=new AuthController(mock(AuthService.class),codes);
        var request=new MockHttpServletRequest();
        String oldSession=request.getSession().getId();
        var response=controller.verifyCode(Map.of("email","test@example.com","code","123456"),request);
        assertEquals(200,response.getStatusCode().value());
        assertEquals(8L,request.getSession().getAttribute("userId"));
        assertNotEquals(oldSession,request.getSession().getId());
    }
}
