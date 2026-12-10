package net.onetechly.brief.service;

import net.onetechly.brief.dto.MessagePage;
import net.onetechly.brief.dto.MessageRequest;
import net.onetechly.brief.entity.Message;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.MessageRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Business rules for messages.
 *
 * The text rules (not blank, at most 255 characters) are enforced by Bean Validation on the
 * request records, so what remains here are the rules that need the database.
 *
 * The three methods that change data are {@code @Transactional}: each one writes the message
 * AND its mention rows. Either both are stored or neither is; a failure half-way leaves
 * nothing behind.
 *
 * 3.0.0: every method takes the board the request is about (security/CurrentBoard decides it)
 * and names it in every query. A post of another board answers exactly as a post that does not
 * exist: it is not found, cannot be edited, and deleting it deletes nothing.
 */
@Service
public class MessageService {

    public static final int DEFAULT_PAGE_SIZE = PageLimits.DEFAULT_PAGE_SIZE;
    public static final int MAX_PAGE_SIZE = PageLimits.MAX_PAGE_SIZE;

    private final MessageRepository messages;
    private final BoardMemberRepository members;
    private final MentionService mentionService;
    private final MentionAlerts alerts;

    public MessageService(MessageRepository messages, BoardMemberRepository members, MentionService mentionService,
                          MentionAlerts alerts) {
        this.messages = messages;
        this.members = members;
        this.mentionService = mentionService;
        this.alerts = alerts;
    }

    @Transactional
    public Message create(int boardId, MessageRequest request) {
        // The author must be a real account and a member of this board (3.0.0): before, any account would do.
        if (request.postedBy() == null || !members.existsByBoardIdAndAccountId(boardId, request.postedBy())) {
            throw new BadRequestException();
        }
        Long time = request.timePostedEpoch();
        if (time == null || time <= 0) {
            time = System.currentTimeMillis() / 1000; // the client sent no time: use now, in epoch seconds
        }
        Message saved = messages.save(new Message(boardId, request.postedBy(), request.messageText(), time));
        // Record who this message mentions, in the same transaction, and alert them (2.8: once it is saved).
        alerts.mentioned(saved, mentionService.index(saved));
        return saved;
    }

    /** Every post of the board, oldest first. */
    public List<Message> getAll(int boardId) {
        return messages.findByBoardIdOrderByMessageIdAsc(boardId);
    }

    /** Optional: either the message, or "nothing there" - also when it is on another board. */
    public Optional<Message> findById(int boardId, int messageId) {
        return messages.findByMessageIdAndBoardId(messageId, boardId);
    }

    /**
     * Deletes a message and returns what was deleted, or an empty Optional if there was nothing
     * to delete. Calling it twice is safe (idempotent).
     */
    @Transactional
    public Optional<Message> delete(int boardId, int messageId) {
        Optional<Message> existing = messages.findByMessageIdAndBoardId(messageId, boardId);
        if (existing.isPresent()) {
            mentionService.remove(messageId);
            messages.delete(existing.get());
        }
        return existing;
    }

    /** Changes only the text. Throws BadRequestException (400) if the id does not exist on this board. */
    @Transactional
    public Message updateText(int boardId, int messageId, String newText) {
        Message message = messages.findByMessageIdAndBoardId(messageId, boardId).orElseThrow(BadRequestException::new);
        message.setMessageText(newText);
        Message saved = messages.save(message);
        // The new text may mention different people; only those it did not mention before are alerted.
        alerts.mentioned(saved, mentionService.index(saved));
        return saved;
    }

    /** One member's posts on the board, oldest first. Empty if they wrote none there, or are not on it. */
    public List<Message> getByAuthor(int boardId, int accountId) {
        return messages.findByBoardIdAndPostedByOrderByMessageIdAsc(boardId, accountId);
    }

    /**
     * One page of messages, newest first.
     *
     * This is "cursor" (or "keyset") paging: instead of "give me page 3", the client says
     * "give me the next 20 below message id 140". New posts arriving at the top cannot shift
     * the pages, so nothing is shown twice or skipped while people are posting.
     *
     * @param boardId  the board (3.0.0)
     * @param authorId only this member's messages, or null for everyone's
     * @param limit    how many to return, 1 to MAX_PAGE_SIZE; null means DEFAULT_PAGE_SIZE
     * @param beforeId return only messages with a smaller id (the oldest one already on screen);
     *                 null starts from the newest
     * @throws BadRequestException (400) if limit or beforeId is out of range
     */
    public MessagePage getPage(int boardId, Integer authorId, Integer limit, Integer beforeId) {
        int size = PageLimits.sizeFor(limit, beforeId);
        // Ask for one row more than the page holds: if it comes back, there are older messages.
        Pageable oneExtra = PageRequest.of(0, size + 1);
        List<Message> rows;
        if (authorId == null) {
            rows = beforeId == null
                    ? messages.findByBoardIdOrderByMessageIdDesc(boardId, oneExtra)
                    : messages.findByBoardIdAndMessageIdLessThanOrderByMessageIdDesc(boardId, beforeId, oneExtra);
        } else {
            rows = beforeId == null
                    ? messages.findByBoardIdAndPostedByOrderByMessageIdDesc(boardId, authorId, oneExtra)
                    : messages.findByBoardIdAndPostedByAndMessageIdLessThanOrderByMessageIdDesc(boardId, authorId, beforeId, oneExtra);
        }
        boolean hasMore = rows.size() > size;
        return new MessagePage(hasMore ? List.copyOf(rows.subList(0, size)) : rows, hasMore);
    }
}
