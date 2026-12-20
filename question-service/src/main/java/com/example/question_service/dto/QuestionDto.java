package com.example.question_service.dto;

import lombok.*;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class QuestionDto {
    private String questionTitle;

    private String category;

    private String option1;

    private String option2;

    private String option3;

    private String option4;
}
