import { ICourse } from 'app/shared/model/course.model';

export interface IKnowledgeLinkRef {
  id: number;
  title: string;
}

export interface IChapter {
  id?: number;
  title?: string;
  orderIndex?: number;
  course?: ICourse;
  knowledgeNodeId?: number | null;
  knowledgeNodeTitle?: string | null;
  knowledgeNodes?: IKnowledgeLinkRef[];
}

export const defaultValue: Readonly<IChapter> = {};
