package com.example.demo.service;

import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LoginCodeServiceTest {
    UserRepository users;
    EmailService email;
    LoginCodeService codes;
    @BeforeEach void setup() {
        users=mock(UserRepository.class); email=mock(EmailService.class);
        codes=new LoginCodeService(users,new BCryptPasswordEncoder(4),email);
    }
    String request(String address) {
        codes.requestCode(address,"127.0.0.1");
        var captor=ArgumentCaptor.forClass(String.class);
        verify(email).sendVerificationEmail(eq(address.trim().toLowerCase()),captor.capture());
        return captor.getValue();
    }
    @Test void signsInExistingUserAndConsumesCode() {
        var user=User.builder().id(4L).email("test@example.com").build();
        when(users.findByEmailIgnoreCase("test@example.com")).thenReturn(Optional.of(user));
        when(users.save(any())).thenAnswer(i->i.getArgument(0));
        String code=request(" Test@example.com ");
        assertEquals(4L,codes.verifyCode("test@example.com",code).getId());
        assertTrue(user.isEmailVerified());
        assertThrows(IllegalArgumentException.class,()->codes.verifyCode("test@example.com",code));
    }
    @Test void createsNewUserOnlyAfterCorrectCode() {
        String code=request("new@example.com");
        verifyNoInteractions(users);
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i->i.getArgument(0));
        User user=codes.verifyCode("new@example.com",code);
        assertEquals("new@example.com",user.getEmail());
        assertTrue(user.isEmailVerified()); assertTrue(user.getPassword().startsWith("$2"));
    }
    @Test void newEmailCodeAccountUsesChosenDisplayName() {
        String code = request("new@example.com");
        when(users.findByEmailIgnoreCase("new@example.com")).thenReturn(Optional.empty());
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
        User user = codes.verifyCode("new@example.com", code, false, "  My Display Name  ");
        assertEquals("My Display Name", user.getName());
    }
    @Test void existingEmailCodeAccountNameIsNotOverwritten() {
        User existing = User.builder().email("existing@example.com").name("Old Name").build();
        String code = request("existing@example.com");
        when(users.findByEmailIgnoreCase("existing@example.com")).thenReturn(Optional.of(existing));
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
        codes.verifyCode("existing@example.com", code, false, "New Name");
        assertEquals("Old Name", existing.getName());
    }
    @Test void codeIsBoundToEmail() {
        String code=request("first@example.com");
        assertThrows(IllegalArgumentException.class,()->codes.verifyCode("second@example.com",code));
        verifyNoInteractions(users);
    }
    @Test void fiveIncorrectAttemptsInvalidateChallenge() {
        String code=request("test@example.com");
        for(int i=0;i<5;i++) assertThrows(IllegalArgumentException.class,()->codes.verifyCode("test@example.com","invalid"));
        assertThrows(IllegalArgumentException.class,()->codes.verifyCode("test@example.com",code));
        verifyNoInteractions(users);
    }
    @Test void immediateResendIsLimited() {
        request("test@example.com");
        assertThrows(LoginCodeService.RateLimitException.class,()->codes.requestCode("TEST@example.com","other-ip"));
        verify(email,times(1)).sendVerificationEmail(anyString(),anyString());
    }
    @Test void failedDeliveryDoesNotCreateUsableChallenge() {
        doThrow(new IllegalStateException("Email unavailable")).when(email).sendVerificationEmail(anyString(),anyString());
        assertThrows(IllegalStateException.class,()->codes.requestCode("test@example.com","ip"));
        assertThrows(IllegalArgumentException.class,()->codes.verifyCode("test@example.com","000000"));
        verifyNoInteractions(users);
    }
    @Test void passwordlessVerificationInvalidatesUnverifiedPassword() {
        User user=User.builder().email("test@example.com").password("attacker-chosen-password").emailVerified(false).build();
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(user));
        when(users.save(any())).thenAnswer(i->i.getArgument(0));
        String code=request("test@example.com");
        codes.verifyCode("test@example.com",code);
        assertNotEquals("attacker-chosen-password",user.getPassword());
    }
    @Test void sameSignupSessionCanKeepChosenPassword() {
        User user=User.builder().email("test@example.com").password("chosen-hash").emailVerified(false).build();
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(user));
        when(users.save(any())).thenAnswer(i->i.getArgument(0));
        String code=request("test@example.com");
        codes.verifyCode("test@example.com",code,true);
        assertEquals("chosen-hash",user.getPassword());
    }
    @Test void rejectsInvalidEmailBeforeSending() {
        assertThrows(IllegalArgumentException.class,()->codes.requestCode("a\n@b.com","ip"));
        verifyNoInteractions(email,users);
    }
}
