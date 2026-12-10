package edu.iu.uits.lms.photoroster.controller;

/*-
 * #%L
 * photoroster
 * %%
 * Copyright (C) 2015 - 2026 Indiana University
 * %%
 * Redistribution and use in source and binary forms, with or without modification,
 * are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * 3. Neither the name of the Indiana University nor the names of its contributors
 *    may be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING,
 * BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE
 * OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED
 * OF THE POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */

import edu.iu.uits.lms.canvas.model.groups.CourseGroup;
import edu.iu.uits.lms.canvas.services.GroupService;
import edu.iu.uits.lms.lti.LTIConstants;
import edu.iu.uits.lms.lti.service.OidcTokenUtils;
import edu.iu.uits.lms.photoroster.model.BackingModel;
import edu.iu.uits.lms.photoroster.service.PhotorosterService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.annotation.Secured;
import org.springframework.security.oauth2.client.ClientAuthorizationRequiredException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import uk.ac.ox.ctl.lti13.security.oauth2.client.lti.authentication.OidcAuthenticationToken;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/app/rest")
@Slf4j
public class PhotorosterRestController extends PhotorosterController {

   @Autowired
   private PhotorosterService photorosterService = null;

   @Autowired
   private GroupService groupService = null;

   @RequestMapping(value = "/people/{courseId}", method = RequestMethod.GET, produces = MediaType.APPLICATION_JSON_VALUE)
   @Secured({LTIConstants.INSTRUCTOR_AUTHORITY, LTIConstants.TA_AUTHORITY, LTIConstants.STUDENT_AUTHORITY})
   public BackingModel getPeople(@PathVariable("courseId") String courseId, HttpServletRequest request) {
      OidcAuthenticationToken token = getValidatedToken(courseId);
      OidcTokenUtils oidcTokenUtils = new OidcTokenUtils(token);

      // Keys the roster cache per user; the roster itself is fetched with the user's own Canvas token
      String canvasUserId = oidcTokenUtils.getUserId();
      log.debug("/people/" + courseId);
      return photorosterService.buildBackingModel(courseId, canvasUserId, request);
   }

   @RequestMapping(value = "/sections/{courseId}", method = RequestMethod.GET, produces = MediaType.APPLICATION_JSON_VALUE)
   @Secured({LTIConstants.INSTRUCTOR_AUTHORITY, LTIConstants.TA_AUTHORITY, LTIConstants.STUDENT_AUTHORITY})
   public Map<String, String> getSections(@PathVariable("courseId") String courseId) {
      log.debug("/sections/" + courseId);
      getValidatedToken(courseId);
      return photorosterService.getSectionMap(courseId);
   }

   /**
    *
    * @param courseId
    * @return a list of {@link CourseGroup}s for the given course. Ordered by group name.
    * Includes an "Ungrouped" group if there are groups in the site
    */
   @RequestMapping(value = "/groups/{courseId}", method = RequestMethod.GET, produces = MediaType.APPLICATION_JSON_VALUE)
   @Secured({LTIConstants.INSTRUCTOR_AUTHORITY, LTIConstants.TA_AUTHORITY, LTIConstants.STUDENT_AUTHORITY})
   public List<CourseGroup> getGroups(@PathVariable("courseId") String courseId) {
      log.debug("/groups/" + courseId);
      getValidatedToken(courseId);

      List<CourseGroup> courseGroups = groupService.getGroupsForCourse(courseId);

      // Sort and add an "Ungrouped" group if groups exist in this course
      if (courseGroups != null && !courseGroups.isEmpty()) {
         courseGroups.sort(Comparator.comparing(CourseGroup::getName, String.CASE_INSENSITIVE_ORDER));
         CourseGroup ungrouped = new CourseGroup();
         ungrouped.setId(PhotorosterService.UNGROUPED_ID);
         ungrouped.setName("Ungrouped");
         courseGroups.add(ungrouped);
      }

      return courseGroups;
   }

   @ExceptionHandler({ClientAuthorizationRequiredException.class, OAuth2AuthorizationException.class})
   public ResponseEntity<Void> handleCanvasOAuth2Failure(Exception exception) {
      // The user's Canvas token is missing or was revoked after the page loaded (the page itself requires consent in
      // PhotorosterController.index). The consent page can't render in a REST response, so return 401; the React app
      // re-loads /app/{courseId} in its own iframe on 401, which runs the consent check again.
      log.warn("Canvas OAuth2 authorization failed mid-session", exception);
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
   }
}
