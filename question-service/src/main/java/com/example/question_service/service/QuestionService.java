package com.example.question_service.service;

import com.example.question_service.dto.QuestionDto;
import com.example.question_service.model.Question;
import com.example.question_service.model.Response;
import com.example.question_service.repository.QuestionRepository;
import com.example.question_service.transformers.QuestionTransformer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class QuestionService {
    @Autowired
    QuestionRepository questionRepository;

    public ResponseEntity<List<Question>> getAllQuestions() {
        try{
            return new ResponseEntity<>(questionRepository.findAll(), HttpStatus.OK);
        }

        catch(Exception e){
            e.printStackTrace();
        }

        return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);

    }

    public ResponseEntity<List<Question>> getAllQuestionsByCategory(String category) {

        try{
            return new ResponseEntity<>(questionRepository.findByCategory(category),HttpStatus.OK);
        }

        catch(Exception e){
            e.printStackTrace();
        }

        return new ResponseEntity<>(questionRepository.findByCategory(category),HttpStatus.BAD_REQUEST);
    }

    public ResponseEntity<String> addQuestion(Question question) {
        questionRepository.save(question);
        return new ResponseEntity<>("success",HttpStatus.CREATED);
    }

    public ResponseEntity<List<Integer>> generateQuestionsForQuiz(String category, int num) {
        List<Question> questions = questionRepository.findRandomQuestionsByCategory(category,num);
        List<Integer> questionId = new ArrayList<>();

        for(Question question:questions){
            questionId.add(question.getId());
        }

        return new ResponseEntity<>(questionId,HttpStatus.OK);
    }

    public ResponseEntity<List<QuestionDto>> getQuestionsById(List<Integer> ids) {

        List<QuestionDto> questionDtos = new ArrayList<>();

        for (Integer id : ids) {

            Optional<Question> savedQuestion = questionRepository.findById(id);

            if (savedQuestion.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            QuestionDto dto =
                    QuestionTransformer.QuesttionToQuestionDto(savedQuestion.get());

            questionDtos.add(dto);
        }

        return ResponseEntity.ok(questionDtos);
    }

    public ResponseEntity<Integer> getScore(List<Response> responses) {
        int score = 0;
        int i =0;
        for(Response response1:responses){
            Question question = questionRepository.findById(response1.getId()).get();

            if(response1.getResponse().equals(question.getRightAnswer())) {
                score++;
            }
        }
        try{
            return new ResponseEntity<>(score,HttpStatus.OK);
        }
        catch(Exception e){
            e.printStackTrace();
        }
        return new ResponseEntity<>(-1,HttpStatus.BAD_REQUEST);
    }

}
