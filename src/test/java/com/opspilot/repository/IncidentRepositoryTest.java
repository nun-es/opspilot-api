package com.opspilot.repository;

import com.opspilot.enums.*;
import com.opspilot.integration.PostgresIntegrationTest;
import com.opspilot.model.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest @Testcontainers
class IncidentRepositoryTest extends PostgresIntegrationTest {
 @Autowired TenantRepository tenants; @Autowired UserRepository users; @Autowired TicketRepository tickets;
 @Autowired ManagedServiceRepository services; @Autowired EntityManager entityManager;
 @Autowired TicketActiveEmbeddingRepository embeddings; @Autowired IncidentRepository incidents;
 @Autowired IncidentTicketRepository links;
 @Autowired PlatformTransactionManager transactionManager;

 @Test void activeSimilarityAndIncidentQueriesAreTenantIsolatedAndPaginated(){
  Tenant own=tenants.saveAndFlush(new Tenant("Own incidents","own-incidents"));Tenant other=tenants.saveAndFlush(new Tenant("Other incidents","other-incidents"));
  User requester=users.saveAndFlush(new User(own,"Requester","own@incidents.test","hash",UserStatus.ACTIVE));User outsider=users.saveAndFlush(new User(other,"Requester","other@incidents.test","hash",UserStatus.ACTIVE));
  Ticket source=active(requester,"Card failure");Ticket related=active(requester,"Payment denied");active(outsider,"Payment denied in another tenant");
  List<ActiveSimilarTicketProjection> found=embeddings.findSimilarActive(own.getId(),source.getId(),vector(),"nomic",Instant.now().minusSeconds(3600),.8,20);
  assertEquals(1,found.size());assertEquals(related.getId(),found.getFirst().getTicketId());
  Incident incident=incidents.saveAndFlush(new Incident(own,null,"Payment outage","Description","Rules"));links.saveAndFlush(new IncidentTicket(incident,source,IncidentAssociationSource.AUTOMATIC,1d));links.saveAndFlush(new IncidentTicket(incident,related,IncidentAssociationSource.AUTOMATIC,.95));
  assertEquals(incident.getId(),incidents.findActiveContainingAny(own.getId(),List.of(source.getId())).getFirst().getId());
  var page=incidents.findPageIds(own.getId(),requester.getId(),true,"SUGGESTED",null,"payment","created-desc",PageRequest.of(0,10));assertEquals(1,page.getTotalElements());assertEquals(incident.getId(),page.getContent().getFirst());
  assertNotNull(incidents.lockTenant(own.getId()));
 }

 @Test void tenantAdvisoryLockSerializesConcurrentCorrelationDecisions() throws Exception {
  UUID tenantId=UUID.randomUUID();TransactionTemplate transaction=new TransactionTemplate(transactionManager);
  CountDownLatch firstLocked=new CountDownLatch(1),releaseFirst=new CountDownLatch(1),secondLocked=new CountDownLatch(1);
  ExecutorService executor=Executors.newFixedThreadPool(2);
  try {
   Future<?> first=executor.submit(()->transaction.executeWithoutResult(status->{incidents.lockTenant(tenantId);firstLocked.countDown();await(releaseFirst);}));
   assertTrue(firstLocked.await(5,TimeUnit.SECONDS));
   Future<?> second=executor.submit(()->transaction.executeWithoutResult(status->{incidents.lockTenant(tenantId);secondLocked.countDown();}));
   assertFalse(secondLocked.await(250,TimeUnit.MILLISECONDS));
   releaseFirst.countDown();assertTrue(secondLocked.await(5,TimeUnit.SECONDS));first.get(5,TimeUnit.SECONDS);second.get(5,TimeUnit.SECONDS);
  } finally {releaseFirst.countDown();executor.shutdownNow();}
 }
 @Test void persistsServiceAndConfirmingUserWithinTenant(){
  Tenant tenant=tenants.saveAndFlush(new Tenant("Confirmed incidents","confirmed-incidents"));
  ManagedService service=services.saveAndFlush(new ManagedService(tenant,"Payments",null));
  User manager=users.saveAndFlush(new User(tenant,"Manager","manager@confirmed.test","hash",UserStatus.ACTIVE));
  Incident incident=incidents.saveAndFlush(new Incident(tenant,service,"Payment outage","Description","Rules"));
  incident.confirm(manager);
  incidents.flush();
  entityManager.clear();
  Incident loaded=incidents.findById(incident.getId()).orElseThrow();
  assertEquals(service.getId(),loaded.getService().getId());
  assertEquals(manager.getId(),loaded.getConfirmedBy().getId());
 }
 private Ticket active(User requester,String title){Ticket ticket=tickets.saveAndFlush(new Ticket(requester,title,"Payment processing unavailable",TicketType.INCIDENT,TicketPriority.HIGH));float[] vector=new float[768];vector[0]=1;embeddings.saveAndFlush(new TicketActiveEmbedding(ticket,vector,"nomic","hash-"+ticket.getId()));return ticket;}
 private String vector(){StringBuilder result=new StringBuilder("[1");for(int i=1;i<768;i++)result.append(",0");return result.append(']').toString();}
 private void await(CountDownLatch latch){try{if(!latch.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Timed out waiting for concurrent test");}catch(InterruptedException exception){Thread.currentThread().interrupt();throw new IllegalStateException(exception);}}
}
