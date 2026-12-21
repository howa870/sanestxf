import type { PatcherRunner, PatcherRunnerKind } from './types';
import { ExternalBackendRunner } from './runners/backendRunner';
import { GitHubActionsRunner } from './runners/githubActionsRunner';

export function resolveActiveRunnerKind(): PatcherRunnerKind {
  const configured = (process.env.PATCHER_RUNNER || 'github-actions').trim().toLowerCase();
  if (configured === 'backend') {
    return 'backend';
  }
  return 'github-actions';
}

export function createPatcherRunner(workRoot: string): PatcherRunner {
  const kind = resolveActiveRunnerKind();
  if (kind === 'backend') {
    return new ExternalBackendRunner(workRoot);
  }
  return new GitHubActionsRunner(workRoot);
}

export * from './types';
