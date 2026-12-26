package com.example.islab1.service;

import com.example.islab1.cache.LogCacheStatistics;
import com.example.islab1.dto.request.CoordinatesRequest;
import com.example.islab1.entity.Coordinates;
import com.example.islab1.mapper.HumanBeingMapper;
import com.example.islab1.repository.CoordinatesRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class CoordinatesService {

    private final CoordinatesRepository coordinatesRepository;
    private final HumanBeingMapper mapper;

    @LogCacheStatistics("Coordinates.resolve")
    public Coordinates resolve(CoordinatesRequest request) {
        if (request.getExistingId() != null) {
            return coordinatesRepository.findById(request.getExistingId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Coordinates not found: " + request.getExistingId()));
        }
        if (request.getX() == null) {
            throw new IllegalArgumentException("X must not be null");
        }
        if (request.getY() == null) {
            throw new IllegalArgumentException("Y must not be null");
        }
        if (!Float.isFinite(request.getX())) {
            throw new IllegalArgumentException("X must be a finite number");
        }
        if (!Float.isFinite(request.getY())) {
            throw new IllegalArgumentException("Y must be a finite number");
        }
        return coordinatesRepository.save(mapper.toCoordinatesEntity(request));
    }
}
