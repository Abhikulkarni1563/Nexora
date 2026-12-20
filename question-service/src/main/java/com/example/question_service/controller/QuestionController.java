package com.example.question_service.controller;

import com.example.question_service.dto.QuestionDto;
import com.example.question_service.model.Question;
import com.example.question_service.model.Response;
import com.example.question_service.service.QuestionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;


@RestController
@RequestMapping("question")
public class QuestionController {
    @Autowired
    QuestionService questionService;

    @GetMapping("allQuestions")
    public ResponseEntity<List<Question>> getAllQuestions() {
        return questionService.getAllQuestions();
    }

    @GetMapping("getByCategory/{category}")
    public ResponseEntity<List<Question>> getAllQuestionsByCategory(@PathVariable("category") String category) {
        return questionService.getAllQuestionsByCategory(category);
    }

    @PostMapping("/addQuestion")
    public ResponseEntity<String> addQuestion(@RequestBody Question question) {
        return questionService.addQuestion(question);
    }

    //generate
    @GetMapping("generate/{category}/{num}")
    public ResponseEntity<List<Integer>> generateQuestionsForQuiz(@PathVariable("category") String category,
                                                                  @PathVariable("num") int num){
        return questionService.generateQuestionsForQuiz(category,num);
    }

    //getQuestions(question_id)
    @PostMapping("getQuestions")
    public ResponseEntity<List<QuestionDto>> getQuestionsById(@RequestBody List<Integer> ids){
        return questionService.getQuestionsById(ids);
    }

    //getScore
    @PostMapping("getScore")
    public ResponseEntity<Integer> getScore(@RequestBody List<Response> responses){
        return questionService.getScore(responses);
    }


}
