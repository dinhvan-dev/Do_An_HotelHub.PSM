package com.hotelhub.assistant.service;

import com.hotelhub.assistant.config.AiProperties;
import com.hotelhub.assistant.dto.request.ChatRequest;
import com.hotelhub.assistant.dto.response.ChatResponse;
import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.common.exception.BusinessException;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Service
public class AssistantServiceImpl implements AssistantService {
    private final AssistantOrchestrator orchestrator;
    private final ChatMemoryService memory;
    private final AiProperties props;
    private final RedissonClient redis;
    public AssistantServiceImpl(AssistantOrchestrator orchestrator,ChatMemoryService memory,AiProperties props,RedissonClient redis) {
        this.orchestrator=orchestrator; this.memory=memory; this.props=props; this.redis=redis;
    }
    @Override
    public void checkRate(String ownerId) {
        long minute= Instant.now().getEpochSecond()/60;
        try {
            RAtomicLong count=redis.getAtomicLong("hotelhub:assistant:rate:"+ownerId+":"+minute);
            long n=count.incrementAndGet();
            if(n==1) count.expire(2, TimeUnit.MINUTES);
            if(n>props.requestsPerMinute()) throw new BusinessException(AssistantErrorCode.TOO_MANY_REQUESTS);
        } catch (BusinessException e) { throw e; }
        catch (RuntimeException e) { throw new BusinessException(AssistantErrorCode.STORAGE_UNAVAILABLE,e); }
    }
    private RLock acquire(String ownerId, String conversationId) {
        try {
            RLock lock=redis.getLock("hotelhub:assistant:chat:"+ownerId+":"+conversationId);
            if (!lock.tryLock()) throw new BusinessException(AssistantErrorCode.CONVERSATION_BUSY);
            return lock;
        } catch(BusinessException e) { throw e; }
        catch(RuntimeException e) { throw new BusinessException(AssistantErrorCode.STORAGE_UNAVAILABLE,e); }
    }
    private void release(RLock lock) {
        try { if(lock.isHeldByCurrentThread()) lock.unlock(); }
        catch(RuntimeException ignored) { /* Redis watchdog/TTL sẽ giải phóng khi mất kết nối. */ }
    }
    @Override
    public ChatResponse chat(String ownerId, ChatRequest request) {
        if(request==null || request.getMessage()==null || request.getMessage().isBlank() ||
                request.getMessage().length()>props.maxMessageLength() ||
                (request.getConversationId()!=null && request.getConversationId().length()>36))
            throw new BusinessException(AssistantErrorCode.INVALID_MESSAGE);
        checkRate(ownerId);
        String id = request.getConversationId();
        String message = request.getMessage().strip();
        if (id == null || id.isBlank()) return orchestrator.run(ownerId, null, message);
        RLock lock=acquire(ownerId, id);
        try {
            return orchestrator.run(ownerId,id,message);
        } finally { release(lock); }
    }
    @Override
    public void deleteConversation(String ownerId,String id) {
        checkRate(ownerId);
        RLock lock=acquire(ownerId, id);
        try { memory.delete(ownerId,id); }
        finally { release(lock); }
    }
}
