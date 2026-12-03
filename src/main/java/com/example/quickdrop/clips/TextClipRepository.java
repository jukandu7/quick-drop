package com.example.quickdrop.clips;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TextClipRepository extends JpaRepository<TextClip, String> {
    List<TextClip> findAllByOrderByCreatedAtDesc();
}
