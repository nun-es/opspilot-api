package com.opspilot.model;

import com.opspilot.enums.*;
import com.opspilot.exception.InvalidIncidentStateException;
import com.opspilot.exception.TenantMismatchException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IncidentTest {
    private Tenant tenant; private ManagedService service; private User manager; private Incident incident;
    @BeforeEach void setup(){tenant=new Tenant("Acme","acme-incidents");ReflectionTestUtils.setField(tenant,"id",UUID.randomUUID());service=new ManagedService(tenant,"Payments",null);ReflectionTestUtils.setField(service,"id",UUID.randomUUID());manager=new User(tenant,"Manager","manager@acme.test","hash",UserStatus.ACTIVE);ReflectionTestUtils.setField(manager,"id",UUID.randomUUID());incident=new Incident(tenant,service,"Payment outage","Related tickets","Rules");ReflectionTestUtils.setField(incident,"id",UUID.randomUUID());}
    @Test void followsHumanControlledLifecycle(){assertEquals(IncidentStatus.SUGGESTED,incident.getStatus());incident.confirm(manager);assertEquals(IncidentStatus.CONFIRMED,incident.getStatus());assertNotNull(incident.getConfirmedAt());assertSame(manager,incident.getConfirmedBy());incident.transitionTo(IncidentStatus.INVESTIGATING);incident.transitionTo(IncidentStatus.RESOLVED);assertNotNull(incident.getResolvedAt());incident.transitionTo(IncidentStatus.INVESTIGATING);assertNull(incident.getResolvedAt());}
    @Test void rejectsInvalidTransitions(){assertThrows(InvalidIncidentStateException.class,()->incident.transitionTo(IncidentStatus.RESOLVED));incident.reject();assertEquals(IncidentStatus.REJECTED,incident.getStatus());assertThrows(InvalidIncidentStateException.class,()->incident.transitionTo(IncidentStatus.CONFIRMED));}
    @Test void recordsSeverityWithoutChangingTickets(){incident.changeSeverity(IncidentSeverity.CRITICAL);assertEquals(IncidentSeverity.CRITICAL,incident.getSeverity());assertEquals(IncidentStatus.SUGGESTED,incident.getStatus());}
    @Test void preventsCrossTenantTicketAssociation(){Tenant other=new Tenant("Other","other-incidents");ReflectionTestUtils.setField(other,"id",UUID.randomUUID());User requester=new User(other,"User","u@other.test","hash",UserStatus.ACTIVE);ReflectionTestUtils.setField(requester,"id",UUID.randomUUID());Ticket ticket=new Ticket(requester,"Failure","Description",TicketType.INCIDENT,TicketPriority.HIGH);ReflectionTestUtils.setField(ticket,"id",UUID.randomUUID());assertThrows(TenantMismatchException.class,()->new IncidentTicket(incident,ticket,IncidentAssociationSource.MANUAL,null));}
}
