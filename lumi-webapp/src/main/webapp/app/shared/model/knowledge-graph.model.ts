export interface IKnowledgeGraphNode {
  id: number;
  title: string;
  type?: string | null;
  subjectId?: number;
  gradeId?: number | null;
  gradeName?: string | null;
  gradeLevel?: number | null;
  semester?: number | null;
  code?: string | null;
  description?: string | null;
  orderIndex?: number | null;
  parentNodeIds?: number[];
  // Local coordinate for visual canvas
  x?: number;
  y?: number;
}

export interface IKnowledgeGraphEdge {
  id?: number | null;
  fromNodeId: number;
  toNodeId: number;
  relationType?: string;
}

export interface IKnowledgeGraph {
  subjectId: number;
  gradeId?: number | null;
  subjectName?: string;
  subjectDescription?: string;
  nodes: IKnowledgeGraphNode[];
  edges: IKnowledgeGraphEdge[];
}

export interface IKnowledgeGraphSubject {
  id: number;
  name: string;
  description?: string;
}

export interface IKnowledgeGraphGrade {
  id: number;
  level: number;
  name: string;
}

export interface IGraphCycleError {
  message?: string;
  cyclePath?: string;
  cycleNodeIds?: number[];
}
