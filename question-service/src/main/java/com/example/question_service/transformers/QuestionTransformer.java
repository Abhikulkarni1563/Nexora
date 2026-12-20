package com.example.question_service.transformers;

import com.example.question_service.dto.QuestionDto;
import com.example.question_service.model.Question;

public class QuestionTransformer {

    public static QuestionDto QuesttionToQuestionDto(Question question){
        return QuestionDto.builder()
                .questionTitle(question.getQuestionTitle())
                .category(question.getCategory())
                .option1(question.getOption1())
                .option2((question.getOption2()))
                .option3(question.getOption3())
                .option4(question.getOption4())
                .build();
    }
}
