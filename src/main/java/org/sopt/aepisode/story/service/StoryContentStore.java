package org.sopt.aepisode.story.service;

import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.story.domain.Scene;
import org.sopt.aepisode.story.domain.SceneSentence;
import org.sopt.aepisode.story.domain.StoryOption;
import org.sopt.aepisode.story.repository.SceneRepository;
import org.sopt.aepisode.story.repository.SceneSentenceRepository;
import org.sopt.aepisode.story.repository.StoryOptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 대본 내용을 재생과 제작에 쓸 선택지, 장면, 문장으로 나눠 저장한다.
@Service
@RequiredArgsConstructor
public class StoryContentStore {

    private final StoryOptionRepository storyOptionRepository;
    private final SceneRepository sceneRepository;
    private final SceneSentenceRepository sceneSentenceRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Long storyId, ScriptContent content) {
        int sequenceNo = saveScenes(storyId, null, content.scenes(), 1);
        List<ScriptContent.Option> options = content.choice().options();
        for (int index = 0; index < options.size(); index++) {
            ScriptContent.Option option = options.get(index);
            StoryOption saved = storyOptionRepository.save(new StoryOption(
                    storyId, index + 1, option.label(), option.desirable(),
                    option.parentGuide().question(), option.parentGuide().activity()));
            sequenceNo = saveScenes(storyId, saved.getId(), option.scenes(), sequenceNo);
        }
    }

    // 다음 장면에 쓸 순서를 돌려준다.
    private int saveScenes(Long storyId, Long optionId, List<ScriptContent.Scene> scenes, int firstSequenceNo) {
        int sequenceNo = firstSequenceNo;
        for (ScriptContent.Scene scene : scenes) {
            String narration = scene.lines().stream().map(ScriptContent.Line::text).collect(Collectors.joining(" "));
            Scene saved = sceneRepository.save(new Scene(storyId, optionId, sequenceNo++, narration));
            saveSentences(saved.getId(), scene.lines());
        }
        return sequenceNo;
    }

    private void saveSentences(Long sceneId, List<ScriptContent.Line> lines) {
        for (int index = 0; index < lines.size(); index++) {
            ScriptContent.Line line = lines.get(index);
            sceneSentenceRepository.save(new SceneSentence(sceneId, index + 1, line.speaker(), line.text()));
        }
    }
}
