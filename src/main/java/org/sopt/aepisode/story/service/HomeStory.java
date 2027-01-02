package org.sopt.aepisode.story.service;

public record HomeStory(Long storyId, String title, String coverImageUrl, Type type) {

    public enum Type {
        MINE,
        RECOMMENDED
    }
}
