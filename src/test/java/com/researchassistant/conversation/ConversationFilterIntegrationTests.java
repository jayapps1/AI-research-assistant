package com.researchassistant.conversation;

import com.researchassistant.conversation.entity.*;
import com.researchassistant.conversation.repository.ConversationRepository;
import com.researchassistant.conversation.service.ConversationService;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@Transactional
class ConversationFilterIntegrationTests {
    @Autowired UserService users; @Autowired UserRepository userRepository;
    @Autowired ConversationService service; @Autowired ConversationRepository conversations;
    User user() {
        var response=users.createUser(new CreateUserRequest("filter-"+UUID.randomUUID()+"@example.test","Password@123","Filter","Fixture","en"));
        return userRepository.findById(response.id()).orElseThrow();
    }
    @Test void recentArchivedTrashAndSearchAreMutuallyExclusiveAndUserScoped() {
        var owner=user();var unrelated=user();
        for(User user:List.of(owner,unrelated))for(var status:ConversationStatus.values()) {
            var c=new Conversation();c.setUser(user);c.setTitle(status+" scoped conversation");c.setStatus(status);conversations.save(c);
        }
        conversations.flush();
        for(var status:ConversationStatus.values()) {
            var result=service.list(owner,status,"scoped",PageRequest.of(0,12));
            assertThat(result.getTotalElements()).isOne();
            assertThat(result.getContent()).allSatisfy(c->{assertThat(c.status()).isEqualTo(status);assertThat(c.userId()).isEqualTo(owner.getId());});
        }
        assertThat(service.list(owner,ConversationStatus.ACTIVE,"absent phrase",PageRequest.of(0,12))).isEmpty();
    }
}
