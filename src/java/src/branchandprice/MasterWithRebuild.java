package branchandprice;

import ilog.concert.*;
import ilog.cplex.IloCplex;

import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import general.Instance;
import general.Point;
import general.Cluster;

public class MasterWithRebuild implements Master
{
	private Instance _instance;
	private IloCplex _cplex;
    private IloObjective _obj; // Objective function
    private IloRange[] _binding; // Constraints
    private IloRange[] _outlying; // Constraints
    private IloRange[] _numberOfClusters;
    private IloRange _numberOfOutliers;
    private IloRange[] _allConstraints;
    private IloNumVar[] _y;
    private IloNumVar[] _w;
    private ArrayList<Cluster> _initialColumns;
    private ArrayList<Column> _columns;
    private Map<IloNumVar, Column> _variables;
    private ArrayList<BranchingDecision> _branchings;

    private double _solvingTime = 0;
    private double _objValue;
    private double[] _previousDuals = null;
    private double[] _duals = null;
    private double _dualStabilizer = 0;
    private boolean _integer = false;

    public MasterWithRebuild(Instance instance)
    {
    	_instance = instance;
    	_columns = new ArrayList<Column>();
    	_branchings = new ArrayList<BranchingDecision>();
    	
    	this.buildModel();
    }
    
    public MasterWithRebuild(Instance instance, boolean integer)
    {
    	_integer = true;
    	_instance = instance;
    	_columns = new ArrayList<Column>();
    	_branchings = new ArrayList<BranchingDecision>();
    	
    	this.buildModel();
    }

    // Builds the master model
    public void buildModel()
    {
//    	System.out.println("Rebuilding master");

    	try
        {
    		long start = System.currentTimeMillis();
        	_variables = new HashMap<IloNumVar, Column>();

        	// Create Cplex
            _cplex = new IloCplex();
            _cplex.setOut(null);

            // Create y and w variables
            _y = new IloNumVar[_instance.getPoints()];
            _w = new IloNumVar[_instance.getPoints()];

            for(int i=0; i<_instance.getPoints(); i++)
            {
            	_y[i] = _integer ? _cplex.boolVar("y" + i) : _cplex.numVar(0, 1, "y" + i);
            	_w[i] = _integer ? _cplex.boolVar("w" + i) : _cplex.numVar(0, _instance.getMaxClusters(), "w" + i);
            }
            
            // Define objective
            IloNumExpr obj = _cplex.numExpr();
            for(int i=0; i<_instance.getPoints(); i++)
            	obj = _cplex.sum(obj, _cplex.prod(-1, _w[i]));
            
            _obj = _cplex.addMinimize(obj);

            // Define binding constraints
            _binding = new IloRange[_instance.getPoints()];
            _outlying = new IloRange[_instance.getPoints()];

            for(int i=0; i<_instance.getPoints(); i++)
            {
            	IloNumExpr lhs1 = _cplex.linearIntExpr();
            	IloNumExpr lhs2 = _cplex.linearIntExpr();

            	lhs1 = _cplex.sum(lhs1, _cplex.prod(-1, _y[i]));
            	lhs2 = _cplex.sum(lhs2, _cplex.prod(-1, _w[i]));

            	_binding[i] = _cplex.addGe(lhs1, 0, "bind" + i);
            	_outlying[i] = _cplex.addGe(lhs2, 0, "out" + i);
            }
            
            // Define constraints on the number of clusters for each class
            _numberOfClusters = new IloRange[_instance.getClasses()];
            
            for(int j=0; j<_instance.getClasses(); ++j)
            	_numberOfClusters[j] = _cplex.addGe(_cplex.linearIntExpr(), -_instance.getClusters(j), "clus" + j);
            
            // Define constraint on the number of outliers
            IloNumExpr lhs = _cplex.linearIntExpr();
            for(int i=0; i<_instance.getPoints(); i++)
            	lhs = _cplex.sum(lhs, _y[i]);

            _numberOfOutliers = _cplex.addGe(lhs, _instance.getPoints() - _instance.getOutliers(), "out");
            
            // Define constraints binding the w and y variables
            for(int i=0; i<_instance.getPoints(); i++)
            {
                IloNumExpr lhs1 = _cplex.linearIntExpr();
                lhs1 = _cplex.sum(lhs1, _w[i]);
                lhs1 = _cplex.sum(lhs1, _cplex.prod(_instance.getMaxClusters(), _y[i]));
                _cplex.addLe(lhs1, _instance.getMaxClusters());
            }

            // Collects all constraints into a single array
            _allConstraints = new IloRange[2 * _instance.getPoints() + _instance.getClasses() + 1];

            int k = 0;
            for(int i=0; i<_instance.getPoints(); i++)
            	_allConstraints[k++] = _binding[i];
            
            for(int i=0; i<_instance.getPoints(); i++)
            	_allConstraints[k++] = _outlying[i];

            for(int j=0; j<_instance.getClasses(); ++j)
            	_allConstraints[k++] = _numberOfClusters[j];
            
            _allConstraints[k++] = _numberOfOutliers;
            
            // Adds all variables from existing columns. Must be eliminated is master is not rebuilt at each node
            int i = 0;
            for(Column column: _columns)
            {
            	if( _branchings.stream().allMatch(b -> b.isCompatible(column)) )
            		addColumnToModel(column, i++);
            }

            // Adds all constraints from branching decisions. Must be eliminated is master is not rebuilt at each node
            for(BranchingDecision bd: _branchings) if( bd instanceof BranchOnOutlier )
            {
            	BranchOnOutlier branch = (BranchOnOutlier)bd;
                IloNumExpr lhs2 = _cplex.linearIntExpr();
            	lhs2 = _cplex.sum(lhs2, _y[branch.getPoint()]);
            	_cplex.addEq(lhs2, branch.mustBeOutlier() ? 0 : 1);
            }
            
            _solvingTime += (System.currentTimeMillis() - start) / 1000.0;
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }

    // Solve the master problem
    public boolean solve(long timeLimit)
    {
        try
        {
            // Set time limit
        	long start = System.currentTimeMillis();
            double timeRemaining = Math.max(1, (timeLimit-System.currentTimeMillis()) / 1000.0);
            
            _cplex.setParam(IloCplex.Param.TimeLimit, timeRemaining); // set time limit in seconds
            _cplex.exportModel("/home/javier/Escritorio/master.lp");

            boolean solved = _cplex.solve();

            _solvingTime += (System.currentTimeMillis() - start) / 1000.0;
            _objValue = _cplex.getObjValue();
            _duals = null;

            // Solve the model
            if( solved == false || _cplex.getStatus() != IloCplex.Status.Optimal )
            {
                if( _cplex.getCplexStatus() == IloCplex.CplexStatus.AbortTimeLim ) //Aborted due to time limit
                    return false;
                else
                    throw new RuntimeException("Master problem solve failed! Status: " + _cplex.getStatus());
            }
            else
            {
//                System.out.println("Master solved - obj: " + _cplex.getObjValue());
//
//                for(IloNumVar var: _variables.keySet()) if( _cplex.getValue(var) > 0 )
//            		System.out.println("  " + var.getName() + " = " + _cplex.getValue(var) + " " + _variables.get(var));
//                
//                for(IloNumVar var: _y)
//            		System.out.println("  " + var.getName() + " = " + _cplex.getValue(var));
//
//                for(IloNumVar var: _w)
//            		System.out.println("  " + var.getName() + " = " + _cplex.getValue(var));

//            	for(IloRange range: _allConstraints)
//            		System.out.println(range + " = " + _cplex.getDual(range));

//              java.util.Iterator it = _cplex.getModel().iterator();
//              while( it.hasNext() )
//              {
//            	  Object obj = it.next();
//            	  System.out.println(obj.getClass().getName());
//            	  if( obj instanceof IloRange)
//            	  System.out.println(obj + " " + _cplex.getDual((IloRange)obj));
//              }

//            	for(IloNumVar var: _variables.keySet())
//            		System.out.println(var.getName() + " RC = " + _cplex.getReducedCost(var));
            }
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
        
        return true;
    }

    // Extracts information from the master problem required by the pricing problems
    public double[] getDuals()
    {
    	if( _duals != null )
    		return _duals;
    	
        try
        {
            _duals = _cplex.getDuals(_allConstraints);
            
            if( _dualStabilizer > 0 && _previousDuals != null )
            {
            	for(int i=0; i<_duals.length && i<_previousDuals.length; ++i)
            		_duals[i] = (1 - _dualStabilizer) * _duals[i] + _dualStabilizer * _previousDuals[i];
            }

            _previousDuals = _duals; // This or the original duals?
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
        
//		for(int i=0; i<_duals.length; ++i)
//			System.out.println("dual[" + i + "] = " + _duals[i]);

        
        return _duals;
    }
    
    // Adds columns ensuring that a feasible solution exists
    public void addFeasibleColumns()
    {
		try
        {
			for(int j=0; j<_instance.getClasses(); ++j)
				addColumn(Column.artificial(_instance, j));
			
			if( _initialColumns != null )
			{
				for(Cluster cluster: _initialColumns) if( cluster.size() > 0 )
					addColumn(Column.regular(cluster, _instance));
	        }
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }

    // Adds a new column to the master problem
    public void addColumn(Cluster cluster)
    {
		if( _columns.stream().anyMatch(c -> !c.isArtificial() && c.getCluster().equals(cluster)) && _dualStabilizer == 0 )
			throw new RuntimeException("Duplicated column added to master! " + cluster);

		try
        {
			Column column = Column.regular(cluster, _instance);
        	addColumnToModel(column, _columns.size());
            _columns.add(column);
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
    }
    
    private void addColumn(Column column) throws IloException
    {
    	addColumnToModel(column, _columns.size());
        _columns.add(column);
    }
    
    private void addColumnToModel(Column column, int index) throws IloException
    {
		// Register column with objective
//    	System.out.println("Registering column - cost: " + column.getCost() + " - " + column.getCluster());
        IloColumn iloColumn = _cplex.column(_obj, column.getCost());

        // Register column with the constraints
        for(int i=0; i<_instance.getPoints(); ++i)
        {
        	Point point = _instance.getPoint(i);

        	if( column.contains(point) )
        		iloColumn = iloColumn.and(_cplex.column(_binding[i], 1));
        	
        	if( point.getClassID() != column.getClassID() && column.covers(point) )
        		iloColumn = iloColumn.and(_cplex.column(_outlying[i], 1));
        }

        iloColumn = iloColumn.and(_cplex.column(_numberOfClusters[column.getCluster().getClassID()], -1));
        
        // Create the variable and store it
        IloNumVar var = _integer ? _cplex.boolVar(iloColumn, "x" + index) : _cplex.numVar(iloColumn, 0, Double.MAX_VALUE, "x" + index);
        _cplex.add(var);
        
        _variables.put(var, column);
    }

    // Gets the solution from the master problem. Returns all non-zero valued columns from the master problem
    public Map<Cluster, Double> getSolution()
    {
        Map<Cluster, Double> ret = new HashMap<Cluster, Double>();
        try
        {
        	for(IloNumVar var: _variables.keySet())
        	{
        		double value = _cplex.getValue(var);
        		if( value > 0.01 )
        			ret.put(_variables.get(var).getCluster(), value);
            }
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }
        
//        System.out.println("Returning solution with " + ret.size() + " clusters");
        return ret;
    }
    
    public double[] getOutliers()
    {
    	double[] ret = null;
    	
    	try
    	{
    		ret = _cplex.getValues(_y);
    	}
    	catch(Exception e)
    	{
    		e.printStackTrace();
    	}
    	
    	return ret;
    }
    
    public boolean isIntegerSolution()
    {
    	if( this.isFeasible() == false )
    		return false;
    	
        try
        {
        	for(IloNumVar var: _variables.keySet())
        	{
        		if( _variables.get(var).isArtificial() )
        			continue;
        		
        		double value = _cplex.getValue(var);
        		if( Math.abs(value - (int)(value + 0.5)) > 0.01 )
        			return false;
            }
        }
        catch (IloException e)
        {
            e.printStackTrace();
        }

        return true;
    }
    
    public double getObjValue()
    {
    	return _objValue;
    }
    
    public boolean isOptimal()
    {
       	try
       	{
       		return _cplex.getStatus() == IloCplex.Status.Optimal;
       	}
       	catch(Exception e)
       	{
       		e.printStackTrace();
       	}
       	
       	return false;
    }
    
    public boolean isFeasible()
    {
    	try
    	{
    		if( _cplex.getStatus() != IloCplex.Status.Optimal || _cplex.getSolnPoolNsolns() == 0 )
    			return false;
    		
        	for(IloNumVar var: _variables.keySet())
        	{
        		if( _variables.get(var).isArtificial() && _cplex.getValue(var) > 0.01 )
        			return false;
            }
        	
        	return true;
    	}
    	catch(Exception e)
    	{
    		e.printStackTrace();
    		
    		try
    		{
    			System.err.println("Cplex status: " + _cplex.getStatus());
    		}
    		catch(Exception ex)
    		{
    			System.err.println("Cold not retrieve Cplex status");
    		}
    	}
    	
    	return false;
    }

    // Closes the master problem
    public void close()
    {
        _cplex.end();
    }

    // Listen to branching decisions
    public void performBranching(BranchingDecision bd)
    {
//    	System.out.println("Master: Perform branching " + bd);
    	_branchings.add(bd);
    	
    	// TODO: Update the model instead of rebuilding it! This changes the construction in this.buildModel()
        this.close();
        this.buildModel();
    }

    // Undo branching decisions during backtracking in the Branch-and-Price tree
    public void reverseBranching(BranchingDecision bd)
    {
//    	System.out.println("Master: Reverse branching " + bd);
    	_branchings.remove(bd);
    }
    
    public Instance getInstance()
    {
    	return _instance;
    }
    
    public ArrayList<Column> getColumns()
    {
    	return _columns;
    }

    public double getSolvingTime()
    {
    	return _solvingTime;
    }

    public void setInitialColumns(ArrayList<Cluster> clusters)
    {
    	_initialColumns = clusters;
    }
   
    public void setDualStabilizer(double value)
    {
    	if( value < 0 || value >= 1 )
    		throw new RuntimeException("Invalid factor for dual stabilization: " + value);

    	_dualStabilizer = value;
    }
    
    public double getDualStabilizer()
    {
    	return _dualStabilizer;
    }
}