package com.opspilot.service;

import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.Incident;
import com.opspilot.model.IncidentTicket;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.IncidentTicketRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties="spring.jpa.properties.hibernate.generate_statistics=true")
@Testcontainers
@Import(IncidentService.class)
class IncidentServiceQueryCountTest extends PostgresIntegrationTest {
    @Autowired IncidentService service;
    @Autowired TenantRepository tenants;
    @Autowired UserRepository users;
    @Autowired TicketRepository tickets;
    @Autowired IncidentRepository incidents;
    @Autowired IncidentTicketRepository links;
    @Autowired EntityManager entityManager;
    @MockitoBean IncidentRealtimeService realtimeService;

    @Test
    void pageAndSummaryUseAConstantNumberOfQueries() {
        Tenant tenant=tenants.saveAndFlush(new Tenant("Query count tenant","incident-query-count"));
        User agent=users.saveAndFlush(new User(tenant,"Agent","agent@query-count.test","hash",UserStatus.ACTIVE));
        createIncidentWithTicket(tenant,agent,"First incident",true);
        createIncidentWithTicket(tenant,agent,"Second incident",true);
        createIncidentWithTicket(tenant,agent,"Hidden incident",false);
        entityManager.flush();
        entityManager.clear();

        Statistics statistics=entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        var page=service.findPage(tenant.getId(),agent.getId(),false,null,null,null,"created-desc",PageRequest.of(0,2));

        assertEquals(2,page.getNumberOfElements());
        assertEquals(4,statistics.getPrepareStatementCount(),
                "page should execute ids, count, incidents and one ticket batch query");

        statistics.clear();
        var summary=service.summary(tenant.getId(),agent.getId(),false);

        assertEquals(2,summary.suggested());
        assertEquals(1,statistics.getPrepareStatementCount(),"summary should be one aggregate query");
    }

    private void createIncidentWithTicket(Tenant tenant,User agent,String title,boolean assigned) {
        Ticket ticket=new Ticket(agent,title+" ticket","Description",TicketType.INCIDENT,TicketPriority.HIGH);
        if(assigned) ticket.assignTo(agent);
        tickets.saveAndFlush(ticket);
        Incident incident=incidents.saveAndFlush(new Incident(tenant,null,title,"Description","Rules"));
        links.saveAndFlush(new IncidentTicket(incident,ticket,IncidentAssociationSource.AUTOMATIC,.9));
    }
}
