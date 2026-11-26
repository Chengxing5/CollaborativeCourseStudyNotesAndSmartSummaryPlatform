package com.example.notes.note.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.note.entity.Note;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface NoteMapper extends BaseMapper<Note> {

    /** 全文检索：仅返回当前用户可见的笔记，兼顾相关度与更新时间。 */
    @Select("""
            SELECT n.* FROM note n
            WHERE n.deleted_at IS NULL
              AND MATCH(n.title, n.content_text) AGAINST (#{q} IN NATURAL LANGUAGE MODE)
              AND (
                    n.author_id = #{userId}
                 OR n.visibility = 'PUBLIC'
                 OR (n.visibility = 'COURSE' AND EXISTS (
                        SELECT 1 FROM course_member m WHERE m.course_id = n.course_id AND m.user_id = #{userId}))
                 OR (n.visibility = 'SELECTED' AND EXISTS (
                        SELECT 1 FROM note_permission p WHERE p.note_id = n.id AND p.user_id = #{userId}))
              )
              AND (#{courseId} IS NULL OR n.course_id = #{courseId})
              AND (#{chapterId} IS NULL OR n.chapter_id = #{chapterId})
              AND (#{tagId} IS NULL OR EXISTS (
                     SELECT 1 FROM note_tag nt WHERE nt.note_id = n.id AND nt.tag_id = #{tagId}))
            ORDER BY MATCH(n.title, n.content_text) AGAINST (#{q} IN NATURAL LANGUAGE MODE) DESC, n.updated_at DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<Note> search(@Param("q") String q,
                      @Param("userId") Long userId,
                      @Param("courseId") Long courseId,
                      @Param("chapterId") Long chapterId,
                      @Param("tagId") Long tagId,
                      @Param("limit") int limit,
                      @Param("offset") int offset);

    /** 与 search 相同条件的总数（用于分页）。 */
    @Select("""
            SELECT COUNT(*) FROM note n
            WHERE n.deleted_at IS NULL
              AND MATCH(n.title, n.content_text) AGAINST (#{q} IN NATURAL LANGUAGE MODE)
              AND (
                    n.author_id = #{userId}
                 OR n.visibility = 'PUBLIC'
                 OR (n.visibility = 'COURSE' AND EXISTS (
                        SELECT 1 FROM course_member m WHERE m.course_id = n.course_id AND m.user_id = #{userId}))
                 OR (n.visibility = 'SELECTED' AND EXISTS (
                        SELECT 1 FROM note_permission p WHERE p.note_id = n.id AND p.user_id = #{userId}))
              )
              AND (#{courseId} IS NULL OR n.course_id = #{courseId})
              AND (#{chapterId} IS NULL OR n.chapter_id = #{chapterId})
              AND (#{tagId} IS NULL OR EXISTS (
                     SELECT 1 FROM note_tag nt WHERE nt.note_id = n.id AND nt.tag_id = #{tagId}))
            """)
    long searchCount(@Param("q") String q,
                     @Param("userId") Long userId,
                     @Param("courseId") Long courseId,
                     @Param("chapterId") Long chapterId,
                     @Param("tagId") Long tagId);

    /** 当前用户可见的笔记（用于问答召回前的权限过滤）。 */
    @Select("""
            SELECT n.* FROM note n
            WHERE n.deleted_at IS NULL AND n.course_id = #{courseId}
              AND (
                    n.author_id = #{userId}
                 OR n.visibility = 'PUBLIC'
                 OR (n.visibility = 'COURSE' AND EXISTS (
                        SELECT 1 FROM course_member m WHERE m.course_id = n.course_id AND m.user_id = #{userId}))
                 OR (n.visibility = 'SELECTED' AND EXISTS (
                        SELECT 1 FROM note_permission p WHERE p.note_id = n.id AND p.user_id = #{userId}))
              )
            ORDER BY n.updated_at DESC
            LIMIT #{limit}
            """)
    List<Note> listVisible(@Param("courseId") Long courseId, @Param("userId") Long userId, @Param("limit") int limit);
}
