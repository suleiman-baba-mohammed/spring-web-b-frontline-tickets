package com.frontline.tickets.service;

import com.frontline.tickets.dto.TicketTypeRequest;
import com.frontline.tickets.dto.TicketTypeResponse;
import com.frontline.tickets.exception.NotFoundException;
import com.frontline.tickets.model.TicketType;
import com.frontline.tickets.repository.EventRepository;
import com.frontline.tickets.repository.TicketTypeRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class TicketTypeService {

    private final TicketTypeRepository ticketTypes;
    private final EventRepository events;

    public TicketTypeService(TicketTypeRepository ticketTypes, EventRepository events) {
        this.ticketTypes = ticketTypes;
        this.events = events;
    }

    public List<TicketTypeResponse> listForEvent(Long eventId) {
        requireEvent(eventId);
        return ticketTypes.findByEventId(eventId).stream().map(TicketTypeService::toResponse).toList();
    }

    public TicketTypeResponse get(Long eventId, Long id) { return toResponse(find(eventId, id)); }

    public TicketTypeResponse create(Long eventId, TicketTypeRequest r) {
        requireEvent(eventId);
        return toResponse(ticketTypes.save(new TicketType(null, eventId, r.name(), r.price(), r.capacity())));
    }

    public TicketTypeResponse update(Long eventId, Long id, TicketTypeRequest r) {
        find(eventId, id);
        return toResponse(ticketTypes.save(new TicketType(id, eventId, r.name(), r.price(), r.capacity())));
    }

    public void delete(Long eventId, Long id) {
        find(eventId, id);
        ticketTypes.deleteById(id);
    }

    private TicketType find(Long eventId, Long id) {
        requireEvent(eventId);
        return findInEvent(eventId, id)
                .orElseThrow(() -> new NotFoundException("Ticket type " + id + " not found for event " + eventId));
    }

    // Returns empty instead of throwing, so claims can answer 422 for a ticket type named in the body.
    Optional<TicketType> findInEvent(Long eventId, Long id) {
        return ticketTypes.findById(id).filter(t -> t.getEventId().equals(eventId));
    }

    private void requireEvent(Long eventId) {
        if (!events.existsById(eventId)) {
            throw new NotFoundException("Event " + eventId + " not found");
        }
    }

    static TicketTypeResponse toResponse(TicketType t) {
        return new TicketTypeResponse(t.getId(), t.getEventId(), t.getName(), t.getPrice(), t.getCapacity());
    }
}
